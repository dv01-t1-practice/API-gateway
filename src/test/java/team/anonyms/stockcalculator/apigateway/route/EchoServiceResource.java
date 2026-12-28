package team.anonyms.stockcalculator.apigateway.route;

import io.quarkus.test.common.QuarkusTestResourceLifecycleManager;
import io.vertx.core.Vertx;
import io.vertx.core.http.HttpServer;
import io.vertx.core.http.HttpServerResponse;
import io.vertx.core.json.JsonObject;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.ServerSocket;
import java.util.Locale;
import java.util.Map;

/**
 * A service answering every request with its method, URI, headers and body as JSON, except paths ending with
 * {@code /html-error}, {@code /empty-error} and {@code /json-error}, which are answered with errors like Quarkus sends.
 * The auth and risk services are routed to it, the parsing service is routed to a closed port.
 */
public class EchoServiceResource implements QuarkusTestResourceLifecycleManager {
    static final String SESSION_COOKIE_OF_LOGIN = "session=e3b8c1f4-2b8d-4f39-9a51-5d3c0f7a1e22; Path=/; HttpOnly";
    static final String JSON_ERROR = "{\"message\":\"HypotheticalTrade is not found\",\"probableSolution\":\"get the ID\"}";

    private Vertx vertx;

    @Override
    public Map<String, String> start() {
        vertx = Vertx.vertx();

        HttpServer server = vertx.createHttpServer()
                .requestHandler(request -> request.body().onSuccess(body -> {
                    if (request.path().endsWith("/interrupted")) {
                        request.response().putHeader("Content-Length", "100")
                                .write("partial")
                                .onSuccess(ignored -> vertx.setTimer(250, timer -> request.connection().close()));
                        return;
                    }
                    if (request.path().endsWith("/no-response")) {
                        return;
                    }
                    if (request.path().endsWith("/problem")) {
                        request.response().setStatusCode(422)
                                .putHeader("Content-Type", "application/problem+json; charset=UTF-8")
                                .end(JSON_ERROR);
                        return;
                    }
                    if (request.path().endsWith("/html-error")) {
                        request.response()
                                .setStatusCode(500)
                                .putHeader("Content-Type", "text/html; charset=utf-8")
                                .end("<html><body><h1>Internal Server Error</h1></body></html>");
                        return;
                    }
                    if (request.path().endsWith("/empty-error")) {
                        request.response().setStatusCode(405).putHeader("Allow", "POST").end();
                        return;
                    }
                    if (request.path().endsWith("/json-error")) {
                        request.response()
                                .setStatusCode(404)
                                .putHeader("Content-Type", "application/json;charset=UTF-8")
                                .end(JSON_ERROR);
                        return;
                    }

                    JsonObject headers = new JsonObject();
                    request.headers().forEach(
                            header -> headers.put(header.getKey().toLowerCase(Locale.ROOT), header.getValue())
                    );

                    HttpServerResponse response = request.response().putHeader("Content-Type", "application/json");
                    if (request.path().equals("/api/v1/auth")) {
                        response.putHeader("Set-Cookie", SESSION_COOKIE_OF_LOGIN);
                    }

                    response.end(
                            new JsonObject()
                                    .put("method", request.method().name())
                                    .put("uri", request.uri())
                                    .put("headers", headers)
                                    .put("body", body.toString())
                                    .encode()
                    );
                }))
                .listen(0)
                .toCompletionStage()
                .toCompletableFuture()
                .join();

        String echoService = "http://localhost:" + server.actualPort();

        return Map.of(
                // A path of a service URI is ignored
                "gateway.services.auth-service", echoService + "/api/v1",
                "gateway.services.risk-service", echoService,
                "gateway.services.parsing-service", "http://localhost:" + closedPort(),
                "gateway.connect-timeout", "3S",
                // The default test port 8081 is the port of the auth service in local runs
                "quarkus.http.test-port", "0"
        );
    }

    @Override
    public void stop() {
        if (vertx != null) {
            vertx.close().toCompletionStage().toCompletableFuture().join();
        }
    }

    private static int closedPort() {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
