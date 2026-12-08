package xyz.e3ndr.localrouter.db;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import co.casterlabs.rakurai.json.Rson;
import co.casterlabs.rakurai.json.element.JsonObject;
import xyz.e3ndr.localrouter.LR;
import xyz.e3ndr.localrouter.inference.InferenceProvider;
import xyz.e3ndr.localrouter.inference.InferenceProviderType;

public class Providers {
    private static Map<String, InferenceProvider> providers = new HashMap<>();

    static {
        try {
            LR.database.prepareStatement("CREATE TABLE IF NOT EXISTS providers (id TEXT PRIMARY KEY NOT NULL, config TEXT NOT NULL);").execute();
        } catch (SQLException e) {}
    }

    public static synchronized void init() {
        try (PreparedStatement ps = LR.database.prepareStatement("SELECT id, config FROM providers;")) {
            ResultSet rs = ps.executeQuery();
            while (rs.next()) {
                String id = rs.getString("id");
                try {
                    JsonObject config = Rson.DEFAULT.fromJson(rs.getString("config"), JsonObject.class);

                    InferenceProviderType type = InferenceProviderType.valueOf(config.getString("type"));
                    InferenceProvider provider = type.factory.apply(id, config);

                    providers.put(id, provider);
                } catch (Exception e) {
                    // A corrupt row must not sink the rest of the fleet. A failed
                    // constructor leaves nothing running (init() runs last), so
                    // nothing needs closing here.
                    e.printStackTrace();
                }
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    public static synchronized List<InferenceProvider> providers() {
        return new ArrayList<>(providers.values());
    }

    public static synchronized InferenceProvider get(String id) {
        return providers.get(id);
    }

    public static synchronized void create(InferenceProviderType type, String id, JsonObject config) {
        if (providers.containsKey(id)) {
            throw new IllegalArgumentException("Provider with ID already exists: " + id);
        }

        // Every constructor ends with init(), which creates the client and starts the
        // health check thread, so a failed construction leaves nothing to clean up.
        InferenceProvider provider = type.factory.apply(id, config);

        try {
            providers.put(id, provider);

            // Sanitize & normalize the config before saving it to the database.
            config = provider.serializeConfig();
            config.put("type", type.name());

            try (PreparedStatement ps = LR.database.prepareStatement("INSERT INTO providers (id, config) VALUES (?, ?);")) {
                ps.setString(1, id);
                ps.setString(2, config.toString());
                ps.execute();
            }
        } catch (RuntimeException | SQLException e) {
            // A provider that cannot be persisted must not stay live - close it so its
            // health check thread and HTTP client go with it.
            e.printStackTrace();
            providers.remove(id);
            try {
                provider.close();
            } catch (Exception ignored) {}
        }

    }

    public static synchronized void remove(String id, boolean clearMetrics) {
        InferenceProvider provider = providers.remove(id);
        if (provider == null) {
            throw new IllegalArgumentException("Provider with ID does not exist: " + id);
        }

        try (PreparedStatement ps = LR.database.prepareStatement("DELETE FROM providers WHERE id = ?;")) {
            ps.setString(1, id);
            ps.execute();
        } catch (SQLException e) {
            e.printStackTrace();
        }

        try {
            provider.close();
        } catch (Exception e) {
            e.printStackTrace();
        }

        // Deleting a provider takes its telemetry with it. The edit path reuses
        // remove with clearMetrics = false so history survives an edit.
        if (clearMetrics) {
            try (PreparedStatement ps = LR.database.prepareStatement("DELETE FROM provider_metrics WHERE provider_id = ?;")) {
                ps.setString(1, id);
                ps.execute();
            } catch (SQLException e) {
                e.printStackTrace();
            }
        }
    }

}
