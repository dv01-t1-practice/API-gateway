package team.anonyms.stockcalculator.apigateway.route;

import io.vertx.core.Vertx;
import io.vertx.core.http.HttpClient;
import io.vertx.core.http.HttpClientOptions;
import io.vertx.core.http.PoolOptions;
import io.vertx.ext.web.Route;
import io.vertx.ext.web.Router;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import lombok.extern.slf4j.Slf4j;
import team.anonyms.stockcalculator.apigateway.config.GatewayConfig;
import team.anonyms.stockcalculator.apigateway.exception.GatewayException;
import team.anonyms.stockcalculator.apigateway.session.SessionResolver;

/**
 * Registers routes of {@link GatewayConfig} in the HTTP router of Quarkus
 */
@Slf4j
@ApplicationScoped
public class GatewayRouter {
    private static final String API_ROOT = "/api/v1";

    private final GatewayConfig config;
    private final SessionResolver sessionResolver;
    private final Vertx vertx;

    public GatewayRouter(GatewayConfig config, SessionResolver sessionResolver, Vertx vertx) {
        this.config = config;
        this.sessionResolver = sessionResolver;
        this.vertx = vertx;
    }

    void registerRoutes(@Observes Router router) {
        router.get(API_ROOT + "/health").handler(context -> context.response().setStatusCode(200).end());

        HttpClient httpClient = vertx.httpClientBuilder()
                .with(new HttpClientOptions().setKeepAlive(true))
                .with(new PoolOptions().setHttp1MaxSize(config.maxConnectionsPerService()))
                // E.g. a restarted service resets idle connections; requests on them fail and are logged on their own
                .withConnectHandler(connection -> connection.exceptionHandler(
                        failure -> log.atWarn()
                                .setMessage("Connection to a service is broken")
                                .addKeyValue("service", connection.remoteAddress())
                                .addKeyValue("error", failure.toString())
                                .log()
                ))
                .build();

        for (GatewayConfig.Route routeConfig : config.routes()) {
            GatewayRoute route = GatewayRoute.of(routeConfig, config.services());
            ProxyHandler proxyHandler = new ProxyHandler(route, httpClient, sessionResolver, config);

            for (String pathRegex : route.pathRegexes()) {
                Route vertxRoute = router.routeWithRegex(pathRegex);
                route.methods().forEach(vertxRoute::method);
                vertxRoute.handler(proxyHandler);
            }

            log.atInfo()
                    .setMessage("Route is registered")
                    .addKeyValue("route", route.id())
                    .addKeyValue("paths", routeConfig.paths())
                    .addKeyValue("methods", route.methods().isEmpty() ? "ALL" : route.methods())
                    .addKeyValue("service", route.serviceName())
                    .addKeyValue("origin", route.origin())
                    .addKeyValue("rewritePath", route.rewritePath())
                    .addKeyValue("authenticated", route.authenticated())
                    .log();
        }

        // Registered after the routes, so it answers only requests no route matches
        router.route(API_ROOT + "/*").handler(
                context -> ErrorResponses.send(
                        context.response(),
                        GatewayException.routeNotFound(context.request().method().name(), context.normalizedPath())
                )
        );

        // Other requests no route matches, e.g. GET /, are answered by Vert.x: with an HTML page for 404 and an empty
        // body for 405
        router.errorHandler(
                404,
                context -> ErrorResponses.send(
                        context.response(),
                        GatewayException.routeNotFound(context.request().method().name(), context.normalizedPath())
                )
        );
        router.errorHandler(
                405,
                context -> ErrorResponses.send(
                        context.response(),
                        GatewayException.methodNotAllowed(context.request().method().name(), context.normalizedPath())
                )
        );
    }
}
