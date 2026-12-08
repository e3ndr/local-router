package xyz.e3ndr.localrouter.routes;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

import co.casterlabs.commons.io.streams.StreamUtil;
import co.casterlabs.rakurai.json.Rson;
import co.casterlabs.rakurai.json.element.JsonObject;
import co.casterlabs.rhs.HttpStatus;
import co.casterlabs.rhs.HttpStatus.StandardHttpStatus;
import co.casterlabs.rhs.protocol.http.HttpResponse;
import co.casterlabs.rhs.protocol.http.HttpResponse.ResponseContent;
import co.casterlabs.rhs.protocol.http.HttpSession;
import xyz.e3ndr.localrouter.InFlight;
import xyz.e3ndr.localrouter.InFlight.InFlightStatus;
import xyz.e3ndr.localrouter.Pools;
import xyz.e3ndr.localrouter.db.Models;
import xyz.e3ndr.localrouter.db.Models.InferenceModelPair;

public class _ProxyHelper {

    static enum RequestType {
        CHAT_COMPLETIONS,
        COMPLETIONS,
        EMBEDDINGS
    }

    static HttpResponse doRequest(HttpSession session, RequestType type) {
        JsonObject body;
        try {
            body = Rson.DEFAULT.fromJson(session.body().string(), JsonObject.class);
        } catch (IOException e) {
            return HttpResponse.newFixedLengthResponse(StandardHttpStatus.BAD_REQUEST, "Invalid JSON body: " + e.getMessage());
        }

        String rawModel = body.getString("model");

        InferenceModelPair imp = Models.resolve(rawModel);
        if (imp == null) {
            return HttpResponse.newFixedLengthResponse(StandardHttpStatus.BAD_REQUEST, "Unknown provider or model: " + rawModel);
        }

        body.put("model", imp.modelId()); // Correct the model ID to be just the model name, without the provider prefix.

        // --------

        final _RequestCleanup cleanup = new _RequestCleanup(Thread.currentThread());

        try {
            cleanup.inFlight = InFlight.register(imp.provider().id(), imp.modelId(), cleanup::interrupt);

            // Local providers share resource pools: join the pool's fair
            // queue. The dispatcher starts this request when it is the head
            // and its provider's constraints allow it, and performs the
            // sleep/wake provider switch when a new provider takes the pool.
            if (!imp.provider().isCloud()) {
                cleanup.poolTicket = Pools.pool(imp.provider().resourcePool())
                    .acquire(imp.provider(), imp.modelId(), cleanup.inFlight);
            }

            cleanup.inFlight.status = InFlightStatus.RUNNING;

            java.net.http.HttpResponse<InputStream> result;
            try {
                result = switch (type) {
                    case CHAT_COMPLETIONS -> imp.provider().v1ChatCompletions(body);
                    case COMPLETIONS -> imp.provider().v1Completions(body);
                    case EMBEDDINGS -> imp.provider().v1Embeddings(body);
                };
            } catch (IOException e) {
                cleanup.close();
                return HttpResponse.newFixedLengthResponse(StandardHttpStatus.INTERNAL_ERROR, "An error occurred whilst fetching completions from: " + imp.provider().id() + "\n\n" + e.getMessage());
            }

            cleanup.streamToClose = result.body();
            if (cleanup.isInterrupted.get()) {
                throw new InterruptedException();
            }

            return new HttpResponse(
                new ResponseContent() {
                    @Override
                    public void close() throws IOException {
                        cleanup.close();
                    }

                    @Override
                    public void write(int recommendedBufferSize, OutputStream out) throws IOException {
                        StreamUtil.streamTransfer(result.body(), out, recommendedBufferSize);
                    }

                    @Override
                    public long length() {
                        return -1;
                    }
                },
                HttpStatus.adapt(result.statusCode(), null)
            )
                .mime(result.headers().firstValue("Content-Type").orElse("application/octet-stream"));
        } catch (InterruptedException e) {
            cleanup.close();
            return HttpResponse.newFixedLengthResponse(StandardHttpStatus.INTERNAL_ERROR, "Request was cancelled.");
        }
    }

}
