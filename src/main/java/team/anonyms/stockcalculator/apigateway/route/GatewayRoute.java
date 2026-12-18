package team.anonyms.stockcalculator.apigateway.route;

import io.vertx.core.http.HttpMethod;
import io.vertx.core.http.RequestOptions;
import team.anonyms.stockcalculator.apigateway.config.GatewayConfig;

import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * A validated route of {@link GatewayConfig}
 *
 * @param pathRegexes regular expressions of the whole normalized path of a request
 * @param methods empty if every method is routed
 * @param rewritePath {@code null} if a request keeps its path
 */
public record GatewayRoute(
        String id,
        String serviceName,
        String host,
        int port,
        boolean ssl,
        List<String> pathRegexes,
        Set<HttpMethod> methods,
        String rewritePath,
        boolean authenticated
) {
    private static final String ANY_SUBPATH = "/**";

    public static GatewayRoute of(GatewayConfig.Route route, Map<String, URI> services) {
        URI uri = services.get(route.service());
        if (uri == null) {
            throw new IllegalArgumentException(
                    "Service of the route is not configured in gateway.services; route=" + route.id()
                            + "; service=" + route.service()
            );
        }

        boolean ssl = "https".equalsIgnoreCase(uri.getScheme());
        if ((!ssl && !"http".equalsIgnoreCase(uri.getScheme())) || uri.getHost() == null) {
            throw new IllegalArgumentException(
                    "URI of a service must be http(s)://host[:port]; service=" + route.service() + "; uri=" + uri
            );
        }

        if (route.paths().isEmpty()) {
            throw new IllegalArgumentException("Route has no paths; route=" + route.id());
        }

        route.rewritePath().ifPresent(path -> requireAbsolute(path, route.id()));

        return new GatewayRoute(
                route.id(),
                route.service(),
                uri.getHost(),
                uri.getPort() != -1 ? uri.getPort() : ssl ? 443 : 80,
                ssl,
                route.paths().stream().map(path -> pathRegex(path, route.id())).toList(),
                route.methods().orElse(List.of()).stream()
                        .map(method -> HttpMethod.valueOf(method.trim().toUpperCase(Locale.ROOT)))
                        .collect(Collectors.toUnmodifiableSet()),
                route.rewritePath().orElse(null),
                route.authenticated()
        );
    }

    /**
     * @return regular expression matching {@code /a/b} and {@code /a/b/} for {@code /a/b};
     * and also every path under {@code /a/b} for {@code /a/b/**}
     */
    static String pathRegex(String path, String routeId) {
        requireAbsolute(path, routeId);

        boolean anySubpath = path.endsWith(ANY_SUBPATH);
        String base = anySubpath ? path.substring(0, path.length() - ANY_SUBPATH.length()) : path;
        if (base.contains("*")) {
            throw new IllegalArgumentException(
                    "Only a trailing /** wildcard is supported in paths; route=" + routeId + "; path=" + path
            );
        }

        if (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }

        return "^" + Pattern.quote(base) + (anySubpath ? "(?:/.*)?$" : "/?$");
    }

    /**
     * @param normalizedPath path of a request without dot segments, which the route is matched by
     * @param query raw query string or {@code null}
     * @return path and query a request is sent to the service with
     */
    public String targetUri(String normalizedPath, String query) {
        String path = rewritePath != null ? rewritePath : normalizedPath;

        return query == null || query.isEmpty() ? path : path + "?" + query;
    }

    public RequestOptions requestOptions(Duration connectTimeout, Duration responseTimeout) {
        return new RequestOptions()
                .setHost(host)
                .setPort(port)
                .setSsl(ssl)
                .setConnectTimeout(connectTimeout.toMillis())
                .setIdleTimeout(responseTimeout.toMillis());
    }

    public String origin() {
        return (ssl ? "https://" : "http://") + host + ":" + port;
    }

    private static void requireAbsolute(String path, String routeId) {
        if (path == null || !path.startsWith("/")) {
            throw new IllegalArgumentException("Paths must start with '/'; route=" + routeId + "; path=" + path);
        }
    }
}
