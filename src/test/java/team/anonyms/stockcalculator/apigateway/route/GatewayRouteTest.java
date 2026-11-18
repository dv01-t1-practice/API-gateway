package team.anonyms.stockcalculator.apigateway.route;

import io.vertx.core.http.HttpMethod;
import org.junit.jupiter.api.Test;
import team.anonyms.stockcalculator.apigateway.config.GatewayConfig;

import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GatewayRouteTest {
    private static final Map<String, URI> SERVICES = Map.of(
            "risk-service", URI.create("http://risk-service:8080/api/v1"),
            "secure-service", URI.create("https://secure-service")
    );

    @Test
    void pathWithWildcardMatchesItselfAndEveryPathUnderIt() {
        String regex = GatewayRoute.pathRegex("/api/v1/scenario/**", "route");

        assertTrue("/api/v1/scenario".matches(regex));
        assertTrue("/api/v1/scenario/".matches(regex));
        assertTrue("/api/v1/scenario/a/b".matches(regex));
        assertFalse("/api/v1/scenarios".matches(regex));
        assertFalse("/api/v1".matches(regex));
    }

    @Test
    void exactPathMatchesOnlyItself() {
        String regex = GatewayRoute.pathRegex("/api/v1/auth", "route");

        assertTrue("/api/v1/auth".matches(regex));
        assertTrue("/api/v1/auth/".matches(regex));
        assertFalse("/api/v1/auth/login".matches(regex));
        assertFalse("/api/v1/authx".matches(regex));
    }

    @Test
    void regexCharactersInPathsAreLiteral() {
        String regex = GatewayRoute.pathRegex("/api/v1/a.b/**", "route");

        assertTrue("/api/v1/a.b/c".matches(regex));
        assertFalse("/api/v1/axb/c".matches(regex));
    }

    @Test
    void requestKeepsPathAndQueryUnlessPathIsRewritten() {
        GatewayRoute kept = GatewayRoute.of(route("risk-service", null, List.of("/api/v1/scenario/**")), SERVICES);
        GatewayRoute rewritten = GatewayRoute.of(
                route("risk-service", "/api/v1/calculator/hypothetical-trade", List.of("/api/v1/calculator/x")),
                SERVICES
        );

        assertEquals("/api/v1/scenario?page=1", kept.targetUri("/api/v1/scenario", "page=1"));
        assertEquals("/api/v1/scenario", kept.targetUri("/api/v1/scenario", null));
        assertEquals(
                "/api/v1/calculator/hypothetical-trade?a=1",
                rewritten.targetUri("/api/v1/calculator/x", "a=1")
        );
    }

    @Test
    void onlySchemeHostAndPortOfServiceAreUsed() {
        GatewayRoute plain = GatewayRoute.of(route("risk-service", null, List.of("/a")), SERVICES);
        GatewayRoute secure = GatewayRoute.of(route("secure-service", null, List.of("/a")), SERVICES);

        assertEquals("http://risk-service:8080", plain.origin());
        assertEquals("https://secure-service:443", secure.origin());
        assertEquals(Set.of(HttpMethod.GET, HttpMethod.POST), plain.methods());
    }

    @Test
    void invalidRoutesAreRejected() {
        assertThrows(
                IllegalArgumentException.class,
                () -> GatewayRoute.of(route("unknown-service", null, List.of("/a")), SERVICES)
        );
        assertThrows(
                IllegalArgumentException.class,
                () -> GatewayRoute.of(route("risk-service", null, List.of("/a/*/b")), SERVICES)
        );
        assertThrows(
                IllegalArgumentException.class,
                () -> GatewayRoute.of(route("risk-service", null, List.of("a/b")), SERVICES)
        );
        assertThrows(
                IllegalArgumentException.class,
                () -> GatewayRoute.of(route("risk-service", "relative", List.of("/a")), SERVICES)
        );
    }

    private static GatewayConfig.Route route(String service, String rewritePath, List<String> paths) {
        return new GatewayConfig.Route() {
            @Override
            public String id() {
                return "route";
            }

            @Override
            public String service() {
                return service;
            }

            @Override
            public List<String> paths() {
                return paths;
            }

            @Override
            public Optional<List<String>> methods() {
                return Optional.of(List.of("get", " POST "));
            }

            @Override
            public Optional<String> rewritePath() {
                return Optional.ofNullable(rewritePath);
            }

            @Override
            public boolean authenticated() {
                return true;
            }
        };
    }
}
