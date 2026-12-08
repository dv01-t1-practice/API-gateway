package team.anonyms.stockcalculator.apigateway.config;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;

import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Routes of the gateway, configured like routes of Spring Cloud Gateway: a request matching paths and methods
 * of a route is proxied to its service as it is, only headers are changed.
 */
@ConfigMapping(prefix = "gateway")
public interface GatewayConfig {
    /**
     * Time to connect to a service; 502 is returned if it is exceeded
     */
    @WithDefault("5S")
    Duration connectTimeout();

    /**
     * 504 is returned if a service sends nothing for this time
     */
    @WithDefault("60S")
    Duration responseTimeout();

    /**
     * Requests to one service sent at the same time; the rest wait for a free connection
     */
    @WithDefault("100")
    int maxConnectionsPerService();

    Session session();

    /**
     * Base URIs of services by name. Only scheme, host and port are used: a path like {@code /api/v1} is ignored,
     * because requests keep their own paths.
     */
    Map<String, URI> services();

    /**
     * Routes in the order of matching: the first route matching a path and a method handles the request
     */
    List<Route> routes();

    interface Session {
        /**
         * Cookie with the ID of a session created by the auth service
         */
        @WithDefault("session")
        String cookieName();

        /**
         * Time to find a session in Redis; 503 is returned if it is exceeded
         */
        @WithDefault("3S")
        Duration lookupTimeout();

        /**
         * Name of the service from {@code gateway.services} that creates sessions. Its authenticated requests also get
         * the ID of the session in {@code X-Session-Id}, so it can end the session; to other services the ID would be
         * a needless credential.
         */
        @WithDefault("auth-service")
        String service();
    }

    interface Route {
        String id();

        /**
         * Name of a service from {@code gateway.services}
         */
        String service();

        /**
         * Paths of the gateway. A path ending with {@code /**} matches the path itself and every path under it.
         */
        List<String> paths();

        /**
         * HTTP methods; every method if not set
         */
        Optional<List<String>> methods();

        /**
         * Path of the service a request is sent to instead of the request path; the query string is kept
         */
        Optional<String> rewritePath();

        /**
         * Whether a valid session is required. The ID of the session user is sent to the service in
         * {@code X-User-Id}, and to the service of sessions the ID of the session in {@code X-Session-Id}; these
         * headers are always removed from requests of clients.
         */
        @WithDefault("true")
        boolean authenticated();
    }
}
