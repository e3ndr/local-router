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

public class RouteV1ChatCompletions implements EndpointProvider {

    @HttpEndpoint(path = "/v1/chat/completions", allowedMethods = {
            HttpMethod.POST
    }, preprocessor = AuthPreprocessor.class, postprocessor = CorsPostprocessor.class)
    public HttpResponse onChatCompletions(HttpSession session, EndpointData<String> data) {
        return _ProxyHelper.doRequest(session, data, RequestType.CHAT_COMPLETIONS);
    }

}
