package xyz.e3ndr.localrouter.routes;

import java.io.IOException;
import java.security.KeyStoreException;
import java.security.NoSuchAlgorithmException;
import java.security.UnrecoverableKeyException;
import java.security.cert.CertificateException;

import co.casterlabs.rhs.HttpServer;
import co.casterlabs.rhs.HttpServerBuilder;
import co.casterlabs.rhs.protocol.api.ApiFramework;
import co.casterlabs.rhs.protocol.http.HttpProtocol;
import xyz.e3ndr.localrouter.util.RakuraiTaskExecutor;

public class ApiServer {

    public static void start() throws UnrecoverableKeyException, KeyStoreException, NoSuchAlgorithmException, CertificateException, IOException {
        ApiFramework framework = new ApiFramework();
        framework.register(new RouteHome());
        framework.register(new RouteProviderProxy());

        framework.register(new RouteV1ChatCompletions());
        framework.register(new RouteV1Completions());
        framework.register(new RouteV1Embeddings());
        framework.register(new RouteV1Models());

        HttpServer server = new HttpServerBuilder()
            .withPort(8080)
            .withBehindProxy(true)
            .withKeepAliveSeconds(60)
            .withMinSoTimeoutSeconds(120)
            .withServerHeader("LocalRouter/1")
            .withTaskExecutor(RakuraiTaskExecutor.INSTANCE)
            .with(new HttpProtocol(), framework.httpHandler)
            .build();

        server.start();
    }

}
