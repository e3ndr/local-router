package xyz.e3ndr.localrouter.metrics;

import java.io.ByteArrayOutputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import co.casterlabs.rakurai.json.Rson;
import co.casterlabs.rakurai.json.element.JsonObject;

import xyz.e3ndr.localrouter.InFlight.InFlightRequest;

/**
 * A pass-through over the provider's response body that meters bytes and
 * extracts token usage as it goes. The client still receives every byte,
 * unchanged.
 *
 * SSE responses are decoded line by line: every "data:" frame is parsed and its
 * usage (if any) is accumulated, and each frame updates the in-flight
 * tokens/s estimate. Regular responses are fully buffered, parsed once, then
 * released. Responses without usage are passed through untouched.
 */
public class MeteringInputStream extends FilterInputStream {
    private static final int BUFFER_SIZE = 8192;

    private final RequestMetrics metrics;
    private final InFlightRequest inFlight;
    private final boolean sse;

    private boolean upstreamEof;

    // SSE: the in-progress line, and the decoded (line-complete) output queue.
    private final ByteArrayOutputStream pendingLine = new ByteArrayOutputStream();
    private byte[] decoded = new byte[BUFFER_SIZE];
    private int decodedPos;
    private int decodedLen;

    // Regular: the fully buffered body.
    private byte[] body;
    private int bodyPos;

    public MeteringInputStream(InputStream in, RequestMetrics metrics, InFlightRequest inFlight, boolean sse) {
        super(in);
        this.metrics = metrics;
        this.inFlight = inFlight;
        this.sse = sse;
    }

    @Override
    public int read(byte[] b, int off, int len) throws IOException {
        if (this.sse) {
            return this.readSse(b, off, len);
        }
        return this.readBody(b, off, len);
    }

    private int readSse(byte[] b, int off, int len) throws IOException {
        // Decode until at least one complete line is queued for the caller.
        while (this.decodedPos >= this.decodedLen) {
            if (this.upstreamEof) {
                return -1;
            }

            byte[] buffer = new byte[BUFFER_SIZE];
            int n = this.in.read(buffer);
            if (n == -1) {
                this.upstreamEof = true;
                this.flushPendingLine();
                continue;
            }

            this.metrics.bytesRecv += n;
            this.metrics.markFirstByte();
            this.markStreamStarted();
            this.feed(buffer, 0, n);
        }

        int n = Math.min(len, this.decodedLen - this.decodedPos);
        System.arraycopy(this.decoded, this.decodedPos, b, off, n);
        this.decodedPos += n;
        return n;
    }

    private int readBody(byte[] b, int off, int len) throws IOException {
        if (this.body == null) {
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] chunk = new byte[BUFFER_SIZE];
            int n;
            while ((n = this.in.read(chunk)) != -1) {
                buffer.write(chunk, 0, n);
                this.metrics.bytesRecv += n;
                this.metrics.markFirstByte();
            }

            this.body = buffer.toByteArray();

            try {
                this.metrics.addUsage(Rson.DEFAULT.fromJson(new String(this.body, StandardCharsets.UTF_8), JsonObject.class));
            } catch (Exception ignored) {} // Non-JSON (e.g. an error body) - no usage.
        }

        int avail = this.body.length - this.bodyPos;
        if (avail <= 0) {
            return -1;
        }

        int n = Math.min(len, avail);
        System.arraycopy(this.body, this.bodyPos, b, off, n);
        this.bodyPos += n;
        return n;
    }

    private void markStreamStarted() {
        if (this.inFlight != null && this.inFlight.streamStartedAt == 0L) {
            this.inFlight.streamStartedAt = System.currentTimeMillis();
        }
    }

    private void feed(byte[] buffer, int off, int len) {
        for (int i = off; i < off + len; i++) {
            if (buffer[i] == '\n') {
                this.processLine();
            } else {
                this.pendingLine.write(buffer[i]);
            }
        }
    }

    private void processLine() {
        byte[] line = this.pendingLine.toByteArray();
        this.pendingLine.reset();
        this.appendDecoded(line);
        this.handleLine(line);
    }

    private void flushPendingLine() {
        if (this.pendingLine.size() > 0) {
            this.processLine();
        }
    }

    private void appendDecoded(byte[] line) {
        int needed = this.decodedLen + line.length;
        if (needed > this.decoded.length) {
            this.decoded = Arrays.copyOf(this.decoded, Math.max(this.decoded.length * 2, needed));
        }
        System.arraycopy(line, 0, this.decoded, this.decodedLen, line.length);
        this.decodedLen += line.length;
    }

    private void handleLine(byte[] line) {
        int start = 0;
        int end = line.length;
        while (start < end && isWhitespace(line[start])) {
            start++;
        }
        while (end > start && isWhitespace(line[end - 1])) {
            end--;
        }

        String text = new String(line, start, end - start, StandardCharsets.UTF_8);

        // "data:" frames are SSE; otherwise the line may be NDJSON (Ollama's
        // native streaming API). Anything that isn't JSON fails to parse and
        // is dropped.
        String payload = text.startsWith("data:") ? text.substring(5).trim() : text;
        if (payload.isEmpty() || "[DONE]".equals(payload)) {
            return;
        }

        try {
            JsonObject frame = Rson.DEFAULT.fromJson(payload, JsonObject.class);
            this.metrics.addUsage(frame);

            // Streams emit one frame per token; the terminal frame (Ollama's
            // done:true, carrying the usage) has no content of its own.
            if (this.inFlight != null && (!frame.containsKey("done") || !frame.getBoolean("done"))) {
                this.metrics.markFirstToken();
                this.inFlight.tokensReceived++;
                long elapsedMs = System.currentTimeMillis() - this.inFlight.streamStartedAt;
                if (elapsedMs > 0) {
                    this.inFlight.tokensPerSecond = this.inFlight.tokensReceived / (elapsedMs / 1000.0);
                }
            }
        } catch (Exception ignored) {}
    }

    private static boolean isWhitespace(byte c) {
        return c == ' ' || c == '\t' || c == '\r' || c == '\n';
    }

}
