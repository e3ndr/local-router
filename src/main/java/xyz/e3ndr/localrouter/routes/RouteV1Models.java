package xyz.e3ndr.localrouter.routes;

import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;

import co.casterlabs.rakurai.json.element.JsonArray;
import co.casterlabs.rakurai.json.element.JsonObject;
import co.casterlabs.rhs.HttpMethod;
import co.casterlabs.rhs.HttpStatus.StandardHttpStatus;
import co.casterlabs.rhs.protocol.api.endpoints.EndpointData;
import co.casterlabs.rhs.protocol.api.endpoints.EndpointProvider;
import co.casterlabs.rhs.protocol.api.endpoints.HttpEndpoint;
import co.casterlabs.rhs.protocol.http.HttpResponse;
import co.casterlabs.rhs.protocol.http.HttpSession;
import xyz.e3ndr.localrouter.db.Models;
import xyz.e3ndr.localrouter.db.Models.ModelAlias;
import xyz.e3ndr.localrouter.db.Providers;
import xyz.e3ndr.localrouter.inference.InferenceProvider;
import xyz.e3ndr.localrouter.inference.Model;
import xyz.e3ndr.localrouter.util.AuthPreprocessor;
import xyz.e3ndr.localrouter.util.CorsPostprocessor;

public class RouteV1Models implements EndpointProvider {

    @HttpEndpoint(path = "/v1/models", allowedMethods = {
            HttpMethod.GET
    }, preprocessor = AuthPreprocessor.class, postprocessor = CorsPostprocessor.class)
    public HttpResponse onGetModels(HttpSession session, EndpointData<Void> data) {
        JsonArray responseData = new JsonArray();

        Map<String, Model> modelMap = new HashMap<>();

        for (InferenceProvider provider : Providers.providers()) {
            try {
                for (Model model : provider.models()) {
                    responseData.add(model.asPrefixed(provider.id()));
                    modelMap.put(provider.id() + "." + model.id(), model);
                }
            } catch (Throwable t) {
                t.printStackTrace();
//                return HttpResponse.newFixedLengthResponse(StandardHttpStatus.INTERNAL_ERROR, "An error occurred whilst fetching models from: " + provider.id() + "\n\n" + t.getMessage());
            }
        }

        try {
            for (ModelAlias alias : Models.aliases()) {
                Model model = modelMap.get(alias.actual());
                if (model != null) {
                    responseData.add(
                        model
                            .asPrefixed("")
                            .put("id", alias.alias())
                    );
                }
            }
        } catch (SQLException e) {
            return HttpResponse.newFixedLengthResponse(StandardHttpStatus.INTERNAL_ERROR, "Error listing Model aliases: " + e.getMessage());
        }

        return HttpResponse.newFixedLengthResponse(
            StandardHttpStatus.OK, new JsonObject()
                .put("object", "list")
                .put("data", responseData)
                .toString(true)
        ).mime("application/json; charset=utf-8");
    }

}
