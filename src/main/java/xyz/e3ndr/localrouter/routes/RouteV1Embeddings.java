package xyz.e3ndr.localrouter.routes;

import co.casterlabs.rhs.HttpMethod;
import co.casterlabs.rhs.protocol.api.endpoints.EndpointData;
import co.casterlabs.rhs.protocol.api.endpoints.EndpointProvider;
import co.casterlabs.rhs.protocol.api.endpoints.HttpEndpoint;
import co.casterlabs.rhs.protocol.http.HttpResponse;
import co.casterlabs.rhs.protocol.http.HttpSession;
import xyz.e3ndr.localrouter.routes._ProxyHelper.RequestType;
import xyz.e3ndr.localrouter.util.AuthPreprocessor;
import xyz.e3ndr.localrouter.util.CorsPostprocessor;

public class RouteV1Embeddings implements EndpointProvider {

    @HttpEndpoint(path = "/v1/embeddings", allowedMethods = {
            HttpMethod.POST
    }, preprocessor = AuthPreprocessor.class, postprocessor = CorsPostprocessor.class)
    public HttpResponse onEmbeddings(HttpSession session, EndpointData<String> data) {
        return _ProxyHelper.doRequest(session, data, RequestType.EMBEDDINGS);
    }

}
