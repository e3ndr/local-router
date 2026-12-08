package xyz.e3ndr.localrouter.metrics;

import co.casterlabs.rakurai.json.element.JsonNumber;
import co.casterlabs.rakurai.json.element.JsonObject;

/**
 * Per-request telemetry: token usage extracted from the provider's response,
 * the processing time (pool lock-wait time is tracked separately and excluded),
 * and the payload sizes. Accumulated as the response is streamed, recorded to
 * the database once when the request completes.
 */
public class RequestMetrics {
    public final String providerId;

    /** The model the request targeted, "unknown" when the request had none. */
    public final String modelId;

    /** The authenticated API key's ID, "_none" when unresolvable. */
    public final String keyId;

    /** When the request was registered, before any pool queue wait. */
    public final long queuedAtMs;

    /** When the request actually started, after any pool lock wait. */
    public final long startedAtMs;

    /** Bytes forwarded to the provider. */
    public final long bytesSent;

    /** Whether the response is an SSE stream (set once the response headers are known). */
    public volatile boolean streamed;

    /** Whether the provider errored (4xx/5xx status or a transport failure). */
    public volatile boolean failed;

    /** When the first response byte arrived, 0 if none. */
    public volatile long firstByteAtMs;

    /** When the first token frame arrived, 0 if none (non-streaming requests). */
    public volatile long firstTokenAtMs;

    /** When the response finished transferring, 0 whilst still in flight. */
    public volatile long finishedAtMs;

    // Token usage, summed across every response frame that carries it.
    public volatile long promptTokens;
    public volatile long completionTokens;
    public volatile long totalTokens;
    public volatile long cachedTokens;
    public volatile long audioPromptTokens;
    public volatile long audioCompletionTokens;
    public volatile long reasoningTokens;
    public volatile long acceptedPredictionTokens;
    public volatile long rejectedPredictionTokens;

    /** Bytes received from the provider. */
    public volatile long bytesRecv;

    public RequestMetrics(String providerId, String modelId, String keyId, long queuedAtMs, long startedAtMs, long bytesSent) {
        this.providerId = providerId;
        this.modelId = modelId != null ? modelId : "unknown";
        this.keyId = keyId != null ? keyId : "_none";
        this.queuedAtMs = queuedAtMs;
        this.startedAtMs = startedAtMs;
        this.bytesSent = bytesSent;
    }

    /**
     * Marks the processing time as finished. Idempotent - call it when the
     * response is fully transferred, and again as a fallback on cleanup.
     */
    public void stop() {
        if (this.finishedAtMs == 0L) {
            this.finishedAtMs = System.currentTimeMillis();
        }
    }

    /**
     * The time spent actually processing the request, excluding the time spent
     * waiting in the pool's queue.
     */
    public long requestTimeMs() {
        long finished = this.finishedAtMs != 0L ? this.finishedAtMs : System.currentTimeMillis();
        return Math.max(0L, finished - this.startedAtMs);
    }

    /**
     * The time spent waiting for the pool's fair queue, not counted towards the
     * request time.
     */
    public long queueWaitMs() {
        return Math.max(0L, this.startedAtMs - this.queuedAtMs);
    }

    /**
     * The time from start to the first response byte, 0 when no byte arrived.
     */
    public long ttfbMs() {
        return this.firstByteAtMs != 0L ? Math.max(0L, this.firstByteAtMs - this.startedAtMs) : 0L;
    }

    /**
     * The time from start to the first token frame, 0 for non-streaming
     * requests (or a stream that never produced a token).
     */
    public long ttftMs() {
        return this.firstTokenAtMs != 0L ? Math.max(0L, this.firstTokenAtMs - this.startedAtMs) : 0L;
    }

    public void markFirstByte() {
        if (this.firstByteAtMs == 0L) {
            this.firstByteAtMs = System.currentTimeMillis();
        }
    }

    public void markFirstToken() {
        if (this.firstTokenAtMs == 0L) {
            this.firstTokenAtMs = System.currentTimeMillis();
        }
    }

    /**
     * Extracts token usage from an inference response body (or a single SSE
     * frame). Understands the OpenAI-style "usage" object, with its nested
     * prompt/completion details, and Ollama's native prompt_eval_count /
     * eval_count. Responses without any usage data are ignored.
     */
    public void addUsage(JsonObject json) {
        if (json.containsKey("usage")) {
            JsonObject usage = json.getObject("usage");
            this.promptTokens += num(usage, "prompt_tokens");
            this.completionTokens += num(usage, "completion_tokens");
            this.totalTokens += num(usage, "total_tokens");

            if (usage.containsKey("prompt_tokens_details")) {
                JsonObject details = usage.getObject("prompt_tokens_details");
                this.cachedTokens += num(details, "cached_tokens");
                this.audioPromptTokens += num(details, "audio_tokens");
            }

            if (usage.containsKey("completion_tokens_details")) {
                JsonObject details = usage.getObject("completion_tokens_details");
                this.reasoningTokens += num(details, "reasoning_tokens");
                this.audioCompletionTokens += num(details, "audio_tokens");
                this.acceptedPredictionTokens += num(details, "accepted_prediction_tokens");
                this.rejectedPredictionTokens += num(details, "rejected_prediction_tokens");
            }

            return;
        }

        if (json.containsKey("prompt_eval_count") || json.containsKey("eval_count")) {
            this.promptTokens += num(json, "prompt_eval_count");
            this.completionTokens += num(json, "eval_count");
        }
    }

    private static long num(JsonObject object, String key) {
        if (!object.containsKey(key)) {
            return 0L;
        }
        JsonNumber number = object.getNumber(key);
        return number != null ? number.longValue() : 0L;
    }

}
