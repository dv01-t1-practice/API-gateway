package team.anonyms.stockcalculator.apigateway.route;

import io.vertx.core.Future;
import io.vertx.core.Handler;
import io.vertx.core.MultiMap;
import io.vertx.core.Vertx;
import io.vertx.core.http.Cookie;
import io.vertx.core.http.HttpClient;
import io.vertx.core.http.HttpHeaders;
import io.vertx.core.http.HttpMethod;
import io.vertx.core.http.HttpServerRequest;
import io.vertx.core.http.HttpServerResponse;
import io.vertx.core.net.HostAndPort;
import io.vertx.core.net.SocketAddress;
import io.vertx.ext.web.RoutingContext;
import io.vertx.httpproxy.ProxyRequest;
import io.vertx.httpproxy.ProxyResponse;
import lombok.extern.slf4j.Slf4j;
import team.anonyms.stockcalculator.apigateway.config.GatewayConfig;
import team.anonyms.stockcalculator.apigateway.exception.ErrorMessage;
import team.anonyms.stockcalculator.apigateway.exception.GatewayException;
import team.anonyms.stockcalculator.apigateway.session.SessionResolver;

import java.time.Duration;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.TimeoutException;

/**
 * Proxies requests of one route to its service. The request and the response are streamed as they are, except headers:
 * <ul>
 *     <li>{@code X-User-Id} is removed from requests of clients and set to the user of the session, because services
 *     trust it;</li>
 *     <li>{@code X-Session-Id} is removed from requests of clients too. Only the service of sessions gets it, set to
 *     the ID of the session, so it can end the session;</li>
 *     <li>{@code Cookie} is removed: services do not use cookies;</li>
 *     <li>{@code X-Forwarded-For}, {@code X-Forwarded-Proto} and {@code X-Forwarded-Host} are added.</li>
 * </ul>
 * An error of a service without a JSON body, e.g. an HTML page, is replaced with {@link ErrorMessage} as JSON.
 */
@Slf4j
public final class ProxyHandler implements Handler<RoutingContext> {
    public static final String USER_ID_HEADER = "X-User-Id";
    public static final String SESSION_ID_HEADER = "X-Session-Id";

    private static final String X_FORWARDED_FOR = "X-Forwarded-For";
    private static final String X_FORWARDED_PROTO = "X-Forwarded-Proto";
    private static final String X_FORWARDED_HOST = "X-Forwarded-Host";

    private final GatewayRoute route;
    private final HttpClient httpClient;
    private final SessionResolver sessionResolver;
    private final String sessionCookieName;
    private final Duration sessionLookupTimeout;
    private final boolean sessionIdSent;
    private final Duration connectTimeout;
    private final Duration responseTimeout;

    /**
     * The session of a request
     *
     * @param id the value of the session cookie
     * @param userId the user of the session
     */
    private record Session(String id, UUID userId) {
    }

    public ProxyHandler(
            GatewayRoute route,
            HttpClient httpClient,
            SessionResolver sessionResolver,
            GatewayConfig config
    ) {
        this.route = route;
        this.httpClient = httpClient;
        this.sessionResolver = sessionResolver;
        this.sessionCookieName = config.session().cookieName();
        this.sessionLookupTimeout = config.session().lookupTimeout();
        this.sessionIdSent = route.serviceName().equals(config.session().service());
        this.connectTimeout = config.connectTimeout();
        this.responseTimeout = config.responseTimeout();
    }

    @Override
    public void handle(RoutingContext context) {
        HttpServerRequest request = context.request();

        if (!hasSupportedTransferEncoding(request)) {
            ErrorResponses.send(context.response(), GatewayException.badRequest("Transfer-Encoding is not supported"));
            return;
        }

        // Pauses the request until its body is sent to the service, so the body is kept during authentication
        ProxyRequest proxyRequest = ProxyRequest.reverseProxy(request);

        authenticate(request)
                .compose(session -> forward(context, proxyRequest, session))
                .onFailure(failure -> handleFailure(context, proxyRequest, failure));
    }

    /**
     * @return the session of the request; {@code null} if the route is public
     */
    private Future<Session> authenticate(HttpServerRequest request) {
        if (!route.authenticated()) {
            return Future.succeededFuture();
        }

        Cookie sessionCookie = request.getCookie(sessionCookieName);
        if (sessionCookie == null || sessionCookie.getValue() == null || sessionCookie.getValue().isBlank()) {
            return Future.failedFuture(GatewayException.missingSession());
        }

        String sessionId = sessionCookie.getValue();
        try {
            UUID.fromString(sessionId);
        } catch (IllegalArgumentException e) {
            return Future.failedFuture(GatewayException.invalidSession());
        }

        // Continues on the context of the request: a request must be handled by one thread
        return Future.fromCompletionStage(
                        sessionResolver.findUserId(sessionId)
                                .ifNoItem().after(sessionLookupTimeout).fail()
                                .subscribeAsCompletionStage(),
                        Vertx.currentContext()
                )
                .recover(failure -> Future.failedFuture(GatewayException.sessionStoreUnavailable(failure)))
                .compose(userId -> userId != null
                        // The cookie value has been found in Redis, so it is the session ID the auth service has created
                        ? Future.succeededFuture(new Session(sessionId, userId))
                        : Future.failedFuture(GatewayException.invalidSession())
                );
    }

    private Future<Void> forward(RoutingContext context, ProxyRequest proxyRequest, Session session) {
        HttpServerRequest request = context.request();

        // The normalized path is sent, so the service gets the same path the route has been matched by
        proxyRequest.setURI(route.targetUri(context.normalizedPath(), request.query()));

        MultiMap headers = proxyRequest.headers();
        headers.remove(USER_ID_HEADER);
        headers.remove(SESSION_ID_HEADER);
        headers.remove(HttpHeaders.COOKIE);
        if (session != null) {
            headers.set(USER_ID_HEADER, session.userId().toString());
            if (sessionIdSent) {
                headers.set(SESSION_ID_HEADER, session.id());
            }
        }
        addForwardedHeaders(request, headers);

        return httpClient.request(route.requestOptions(connectTimeout, responseTimeout))
                .compose(proxyRequest::send)
                .compose(proxyResponse -> sendResponse(context, proxyResponse));
    }

    /**
     * Sends the response of the service as it is, except an error without a JSON body, e.g. an HTML page of Quarkus or
     * an empty body: it is replaced with {@link ErrorMessage} as JSON with the same status, so clients get JSON for
     * every error
     */
    private Future<Void> sendResponse(RoutingContext context, ProxyResponse proxyResponse) {
        HttpServerRequest request = context.request();
        int status = proxyResponse.getStatusCode();
        String contentType = proxyResponse.headers().get(HttpHeaders.CONTENT_TYPE);

        // A response to HEAD has no body
        if (status < 400 || isJson(contentType) || request.method() == HttpMethod.HEAD) {
            return proxyResponse.send();
        }

        GatewayException exception = GatewayException.serviceError(
                status,
                route.serviceName(),
                request.method().name(),
                context.normalizedPath(),
                Objects.requireNonNullElse(request.getHeader(HttpHeaders.CONTENT_TYPE), "none")
        );

        (status >= 500 ? log.atWarn() : log.atDebug())
                .setMessage("Error of the service without JSON is replaced")
                .addKeyValue("route", route.id())
                .addKeyValue("method", request.method())
                .addKeyValue("path", context.normalizedPath())
                .addKeyValue("status", status)
                .addKeyValue("contentType", contentType)
                .log();

        String allowedMethods = proxyResponse.headers().get(HttpHeaders.ALLOW);

        // Reads the body of the service to the end, so the connection to the service is reused
        proxyResponse.release();

        if (allowedMethods != null) {
            context.response().putHeader(HttpHeaders.ALLOW, allowedMethods);
        }

        return ErrorResponses.send(context.response(), exception);
    }

    /**
     * @return whether the media type is {@code application/json} or a JSON type like {@code application/problem+json}
     */
    private static boolean isJson(String contentType) {
        if (contentType == null) {
            return false;
        }

        String mediaType = contentType.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);

        return mediaType.equals("application/json") || mediaType.endsWith("+json");
    }

    private void handleFailure(RoutingContext context, ProxyRequest proxyRequest, Throwable failure) {
        HttpServerResponse response = context.response();

        if (response.closed()) {
            log.atDebug()
                    .setMessage("Client has disconnected before the response is sent")
                    .addKeyValue("route", route.id())
                    .addKeyValue("path", context.normalizedPath())
                    .log();
            return;
        }

        if (response.headWritten()) {
            // The response of the service is being sent already, so the client can only be disconnected
            log.atWarn()
                    .setMessage("Response of the service is interrupted")
                    .addKeyValue("route", route.id())
                    .addKeyValue("path", context.normalizedPath())
                    .addKeyValue("error", failure.toString())
                    .log();
            response.reset();
            return;
        }

        GatewayException exception = failure instanceof GatewayException gatewayException
                ? gatewayException
                : failure instanceof TimeoutException
                ? GatewayException.serviceTimeout(route.serviceName(), failure)
                : GatewayException.serviceUnavailable(route.serviceName(), failure);

        if (exception.getStatus() >= 500) {
            log.atWarn()
                    .setMessage("Request is not proxied")
                    .addKeyValue("route", route.id())
                    .addKeyValue("method", context.request().method())
                    .addKeyValue("path", context.normalizedPath())
                    .addKeyValue("status", exception.getStatus())
                    .addKeyValue("error", exception.getCause() != null ? exception.getCause().toString() : null)
                    .log();
        } else {
            log.atDebug()
                    .setMessage("Request is rejected")
                    .addKeyValue("route", route.id())
                    .addKeyValue("path", context.normalizedPath())
                    .addKeyValue("status", exception.getStatus())
                    .addKeyValue("reason", exception.getMessage())
                    .log();
        }

        // Discards the body of the request, which is not sent to the service
        proxyRequest.release();
        ErrorResponses.send(response, exception);
    }

    private static boolean hasSupportedTransferEncoding(HttpServerRequest request) {
        return request.headers().getAll(HttpHeaders.TRANSFER_ENCODING).stream()
                .allMatch(value -> "chunked".equalsIgnoreCase(value.trim()));
    }

    private static void addForwardedHeaders(HttpServerRequest request, MultiMap headers) {
        SocketAddress client = request.remoteAddress();
        if (client != null && client.hostAddress() != null) {
            String forwardedFor = headers.get(X_FORWARDED_FOR);
            headers.set(
                    X_FORWARDED_FOR,
                    forwardedFor == null || forwardedFor.isBlank()
                            ? client.hostAddress()
                            : forwardedFor + ", " + client.hostAddress()
            );
        }

        // A reverse proxy in front of the gateway knows the original scheme and host better
        if (!headers.contains(X_FORWARDED_PROTO)) {
            headers.set(X_FORWARDED_PROTO, request.scheme());
        }

        HostAndPort authority = request.authority();
        if (!headers.contains(X_FORWARDED_HOST) && authority != null) {
            headers.set(X_FORWARDED_HOST, authority.toString());
        }
    }
}
