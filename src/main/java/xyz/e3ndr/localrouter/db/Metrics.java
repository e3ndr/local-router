package xyz.e3ndr.localrouter.db;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;

import co.casterlabs.rakurai.json.element.JsonObject;
import xyz.e3ndr.localrouter.LR;
import xyz.e3ndr.localrouter.metrics.RequestMetrics;

/**
 * Per-provider, per-model, per-API-key telemetry, persisted in the database.
 * Counters are cumulative since the last reset; request times, latencies, and
 * byte totals are sums (with sample counts where applicable), so the UI can
 * derive averages. The table is disposable - a schema change wipes it.
 */
public class Metrics {

    /** The counter columns, in table order (excluding the keys and last_used). */
    static final String[] COUNTERS = {
        "requests", "requests_failed", "stream_requests",
        "prompt_tokens", "completion_tokens", "total_tokens",
        "cached_tokens", "audio_prompt_tokens", "audio_completion_tokens",
        "reasoning_tokens", "accepted_prediction_tokens", "rejected_prediction_tokens",
        "request_time_ms", "queue_wait_ms", "ttft_ms", "ttfb_ms", "ttft_samples", "ttfb_samples",
        "bytes_sent", "bytes_recv"
    };

    static {
        try {
            boolean hasModelId = false;
            boolean hasKeyId = false;
            try (PreparedStatement ps = LR.database.prepareStatement("PRAGMA table_info(provider_metrics);")) {
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        String name = rs.getString("name");
                        hasModelId |= "model_id".equals(name);
                        hasKeyId |= "key_id".equals(name);
                    }
                }
            }

            // The table is disposable (resettable counters) - a schema change is a wipe.
            if (!hasModelId || !hasKeyId) {
                LR.database.prepareStatement("DROP TABLE IF EXISTS provider_metrics;").execute();
            }

            LR.database.prepareStatement(
                "CREATE TABLE IF NOT EXISTS provider_metrics (" +
                "provider_id TEXT NOT NULL, " +
                "model_id TEXT NOT NULL, " +
                "key_id TEXT NOT NULL, " +
                "requests INTEGER NOT NULL DEFAULT 0, " +
                "requests_failed INTEGER NOT NULL DEFAULT 0, " +
                "stream_requests INTEGER NOT NULL DEFAULT 0, " +
                "prompt_tokens INTEGER NOT NULL DEFAULT 0, " +
                "completion_tokens INTEGER NOT NULL DEFAULT 0, " +
                "total_tokens INTEGER NOT NULL DEFAULT 0, " +
                "cached_tokens INTEGER NOT NULL DEFAULT 0, " +
                "audio_prompt_tokens INTEGER NOT NULL DEFAULT 0, " +
                "audio_completion_tokens INTEGER NOT NULL DEFAULT 0, " +
                "reasoning_tokens INTEGER NOT NULL DEFAULT 0, " +
                "accepted_prediction_tokens INTEGER NOT NULL DEFAULT 0, " +
                "rejected_prediction_tokens INTEGER NOT NULL DEFAULT 0, " +
                "request_time_ms INTEGER NOT NULL DEFAULT 0, " +
                "queue_wait_ms INTEGER NOT NULL DEFAULT 0, " +
                "ttft_ms INTEGER NOT NULL DEFAULT 0, " +
                "ttfb_ms INTEGER NOT NULL DEFAULT 0, " +
                "ttft_samples INTEGER NOT NULL DEFAULT 0, " +
                "ttfb_samples INTEGER NOT NULL DEFAULT 0, " +
                "bytes_sent INTEGER NOT NULL DEFAULT 0, " +
                "bytes_recv INTEGER NOT NULL DEFAULT 0, " +
                "last_used INTEGER NOT NULL DEFAULT 0, " +
                "PRIMARY KEY (provider_id, model_id, key_id));"
            ).execute();
        } catch (SQLException e) {}
    }

    /**
     * Atomically folds one completed request's telemetry into its
     * provider+model+key row's running totals.
     */
    public static synchronized void record(RequestMetrics metrics) {
        try (PreparedStatement ps = LR.database.prepareStatement(
            "INSERT INTO provider_metrics (provider_id, model_id, key_id, requests, requests_failed, stream_requests, prompt_tokens, completion_tokens, total_tokens, cached_tokens, audio_prompt_tokens, audio_completion_tokens, reasoning_tokens, accepted_prediction_tokens, rejected_prediction_tokens, request_time_ms, queue_wait_ms, ttft_ms, ttfb_ms, ttft_samples, ttfb_samples, bytes_sent, bytes_recv, last_used) " +
            "VALUES (?, ?, ?, 1, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) " +
            "ON CONFLICT(provider_id, model_id, key_id) DO UPDATE SET " +
            "requests = requests + 1, " +
            "requests_failed = requests_failed + excluded.requests_failed, " +
            "stream_requests = stream_requests + excluded.stream_requests, " +
            "prompt_tokens = prompt_tokens + excluded.prompt_tokens, " +
            "completion_tokens = completion_tokens + excluded.completion_tokens, " +
            "total_tokens = total_tokens + excluded.total_tokens, " +
            "cached_tokens = cached_tokens + excluded.cached_tokens, " +
            "audio_prompt_tokens = audio_prompt_tokens + excluded.audio_prompt_tokens, " +
            "audio_completion_tokens = audio_completion_tokens + excluded.audio_completion_tokens, " +
            "reasoning_tokens = reasoning_tokens + excluded.reasoning_tokens, " +
            "accepted_prediction_tokens = accepted_prediction_tokens + excluded.accepted_prediction_tokens, " +
            "rejected_prediction_tokens = rejected_prediction_tokens + excluded.rejected_prediction_tokens, " +
            "request_time_ms = request_time_ms + excluded.request_time_ms, " +
            "queue_wait_ms = queue_wait_ms + excluded.queue_wait_ms, " +
            "ttft_ms = ttft_ms + excluded.ttft_ms, " +
            "ttfb_ms = ttfb_ms + excluded.ttfb_ms, " +
            "ttft_samples = ttft_samples + excluded.ttft_samples, " +
            "ttfb_samples = ttfb_samples + excluded.ttfb_samples, " +
            "bytes_sent = bytes_sent + excluded.bytes_sent, " +
            "bytes_recv = bytes_recv + excluded.bytes_recv, " +
            "last_used = excluded.last_used;"
        )) {
            ps.setString(1, metrics.providerId);
            ps.setString(2, metrics.modelId);
            ps.setString(3, metrics.keyId);
            ps.setLong(4, metrics.failed ? 1 : 0);
            ps.setLong(5, metrics.streamed ? 1 : 0);
            ps.setLong(6, metrics.promptTokens);
            ps.setLong(7, metrics.completionTokens);
            ps.setLong(8, metrics.totalTokens);
            ps.setLong(9, metrics.cachedTokens);
            ps.setLong(10, metrics.audioPromptTokens);
            ps.setLong(11, metrics.audioCompletionTokens);
            ps.setLong(12, metrics.reasoningTokens);
            ps.setLong(13, metrics.acceptedPredictionTokens);
            ps.setLong(14, metrics.rejectedPredictionTokens);
            ps.setLong(15, metrics.requestTimeMs());
            ps.setLong(16, metrics.queueWaitMs());
            ps.setLong(17, metrics.ttftMs());
            ps.setLong(18, metrics.ttfbMs());
            ps.setLong(19, metrics.ttftMs() > 0 ? 1 : 0);
            ps.setLong(20, metrics.ttfbMs() > 0 ? 1 : 0);
            ps.setLong(21, metrics.bytesSent);
            ps.setLong(22, metrics.bytesRecv);
            ps.setLong(23, System.currentTimeMillis());
            ps.execute();
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    /**
     * The provider's running totals, per API key and per model. Empty when the
     * provider has no recorded requests.
     */
    public static synchronized Map<String, Map<String, JsonObject>> byKeyAndModel(String providerId) {
        Map<String, Map<String, JsonObject>> byKey = new LinkedHashMap<>();
        try (PreparedStatement ps = LR.database.prepareStatement(
            "SELECT * FROM provider_metrics WHERE provider_id = ?;"
        )) {
            ps.setString(1, providerId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    JsonObject row = new JsonObject();
                    for (String counter : COUNTERS) {
                        row.put(counter, rs.getLong(counter));
                    }
                    row.put("last_used", rs.getLong("last_used"));
                    byKey
                        .computeIfAbsent(rs.getString("key_id"), (k) -> new LinkedHashMap<>())
                        .put(rs.getString("model_id"), row);
                }
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return byKey;
    }

    /**
     * The running totals per API key, summed across all providers and models.
     * Empty when there are no recorded requests at all.
     */
    public static synchronized Map<String, JsonObject> byKey() {
        Map<String, JsonObject> byKey = new LinkedHashMap<>();
        try (PreparedStatement ps = LR.database.prepareStatement(
            "SELECT key_id, " +
            "SUM(requests), SUM(requests_failed), SUM(stream_requests), " +
            "SUM(prompt_tokens), SUM(completion_tokens), SUM(total_tokens), " +
            "SUM(cached_tokens), SUM(audio_prompt_tokens), SUM(audio_completion_tokens), " +
            "SUM(reasoning_tokens), SUM(accepted_prediction_tokens), SUM(rejected_prediction_tokens), " +
            "SUM(request_time_ms), SUM(queue_wait_ms), SUM(ttft_ms), SUM(ttfb_ms), " +
            "SUM(ttft_samples), SUM(ttfb_samples), SUM(bytes_sent), SUM(bytes_recv), " +
            "MAX(last_used) " +
            "FROM provider_metrics GROUP BY key_id;"
        )) {
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    JsonObject row = new JsonObject();
                    int i = 2;
                    for (String counter : COUNTERS) {
                        row.put(counter, rs.getLong(i++));
                    }
                    row.put("last_used", rs.getLong(i));
                    byKey.put(rs.getString(1), row);
                }
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return byKey;
    }

    /**
     * Sums a set of counter rows into a single row (last_used is the max, not
     * the sum).
     */
    public static JsonObject totalize(Collection<JsonObject> rows) {
        JsonObject total = new JsonObject();
        for (String counter : COUNTERS) {
            long sum = 0L;
            for (JsonObject row : rows) {
                sum += row.getNumber(counter).longValue();
            }
            total.put(counter, sum);
        }

        long lastUsed = 0L;
        for (JsonObject row : rows) {
            lastUsed = Math.max(lastUsed, row.getNumber("last_used").longValue());
        }
        total.put("last_used", lastUsed);
        return total;
    }

    public static JsonObject totalize(Map<String, JsonObject> rows) {
        return totalize(rows.values());
    }

    /**
     * Sums two counter rows (last_used is the max, not the sum).
     */
    public static JsonObject sum(JsonObject a, JsonObject b) {
        JsonObject out = new JsonObject();
        for (String counter : COUNTERS) {
            out.put(counter, a.getNumber(counter).longValue() + b.getNumber(counter).longValue());
        }
        out.put("last_used", Math.max(a.getNumber("last_used").longValue(), b.getNumber("last_used").longValue()));
        return out;
    }

    public static synchronized void reset() {
        try (PreparedStatement ps = LR.database.prepareStatement("DELETE FROM provider_metrics;")) {
            ps.execute();
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

}
