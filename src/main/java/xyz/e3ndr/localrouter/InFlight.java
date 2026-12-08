package xyz.e3ndr.localrouter;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.UUID;

import co.casterlabs.rakurai.json.annotating.JsonClass;
import co.casterlabs.rakurai.json.annotating.JsonExclude;
import lombok.RequiredArgsConstructor;

public class InFlight {
    private static final ConcurrentMap<String, InFlightRequest> requestsInFlight = new ConcurrentHashMap<>();

    public static InFlightRequest register(String providerId, String modelId, Runnable cancel) {
        InFlightRequest request = new InFlightRequest(UUID.randomUUID().toString(), providerId, modelId, cancel);
        requestsInFlight.put(request.id, request);
        return request;
    }

    public static void cancel(String id) {
        InFlightRequest request = requestsInFlight.get(id);
        if (request != null) {
            request.cancel();
        }
    }

    public static List<InFlightRequest> inFlight() {
        return new ArrayList<>(requestsInFlight.values());
    }

    private static void unregister(String id) {
        requestsInFlight.remove(id);
    }

    @RequiredArgsConstructor
    @JsonClass(exposeAll = true)
    public static class InFlightRequest {
        public final String id;

        public final String providerId;
        public final String modelId;

        public volatile InFlightStatus status = InFlightStatus.WAITING;

        /** Whether the response is an SSE stream. */
        public volatile boolean streaming;

        /** When the response stream started being consumed, 0 if it hasn't. */
        public volatile long streamStartedAt;

        /** Data frames received so far (approximately one per token for OpenAI-style streams). */
        public volatile long tokensReceived;

        /** Estimated throughput in tokens/s, refreshed as frames arrive. */
        public volatile double tokensPerSecond;

        private final @JsonExclude Runnable cancel;

        public void cancel() {
            this.status = InFlightStatus.CANCELLED;
            this.cancel.run();
        }

        public void markCompleted() {
            unregister(this.id);
        }

    }

    public static enum InFlightStatus {
        WAITING,
        RUNNING,
        CANCELLED
    }

}
