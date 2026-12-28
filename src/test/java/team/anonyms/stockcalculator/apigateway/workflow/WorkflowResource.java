package team.anonyms.stockcalculator.apigateway.workflow;

import com.sun.net.httpserver.HttpServer;
import io.quarkus.test.common.QuarkusTestResourceLifecycleManager;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class WorkflowResource implements QuarkusTestResourceLifecycleManager {
    private final Path root = Path.of(System.getProperty("dv01.root", "..")).toAbsolutePath().normalize();
    private final Deque<AutoCloseable> resources = new ArrayDeque<>();
    private final String password = UUID.randomUUID().toString();

    @Override
    public Map<String, String> start() {
        try {
            String market = startMarket();
            var kafka = start(new KafkaContainer("apache/kafka:4.1.2"));
            var authDb = start(new PostgreSQLContainer("postgres:15"));
            var riskDb = start(new PostgreSQLContainer("postgres:17"));
            var parsingDb = start(new PostgreSQLContainer("postgres:17"));
            String sessions = redis();

            var authConfig = datasource(authDb);
            authConfig.put("quarkus.redis.hosts", sessions);
            authConfig.put("quarkus.redis.password", password);
            var auth = launch("auth-service", authConfig);

            var riskConfig = datasource(riskDb);
            riskConfig.put("quarkus.redis.hosts", redis());
            riskConfig.put("quarkus.redis.password", password);
            riskConfig.put("kafka.bootstrap.servers", kafka.getBootstrapServers());
            riskConfig.put("mp.messaging.incoming.parsing-results.auto.offset.reset", "earliest");
            var risk = launch("risk-service", riskConfig);

            var parsingConfig = datasource(parsingDb);
            parsingConfig.put("kafka.bootstrap.servers", kafka.getBootstrapServers());
            parsingConfig.put("quarkus.scheduler.enabled", "false");
            parsingConfig.put("quarkus.rest-client.moex-iss.url", market);
            parsingConfig.put("quarkus.rest-client.moex-passport.url", market);
            parsingConfig.put("moex.iss.min-request-interval", "PT0S");
            parsingConfig.put("moex.iss.request-timeout", "PT2S");
            parsingConfig.put("moex.iss.max-attempts", "1");
            var parsing = launch("parsing-service", parsingConfig);

            String authUrl = auth.address();
            var seed = authDb.execInContainer("psql", "-U", authDb.getUsername(), "-d", authDb.getDatabaseName(),
                    "-v", "ON_ERROR_STOP=1", "-c", """
                    INSERT INTO allowed_emails (id, email, created_at)
                    VALUES (gen_random_uuid(), 'owner@example.org', now()),
                           (gen_random_uuid(), 'other@example.org', now())
                    """);
            if (seed.getExitCode() != 0) {
                throw new IllegalStateException(seed.getStderr());
            }

            return Map.of(
                    "gateway.services.auth-service", authUrl,
                    "gateway.services.risk-service", risk.address(),
                    "gateway.services.parsing-service", parsing.address(),
                    "quarkus.redis.hosts", sessions,
                    "quarkus.redis.password", password,
                    "quarkus.http.test-port", "0"
            );
        } catch (Exception e) {
            stop();
            throw new IllegalStateException("Cannot start DV01 test services", e);
        }
    }

    private <T extends GenericContainer<?>> T start(T container) {
        resources.push(container);
        container.start();
        return container;
    }

    private String redis() {
        var redis = start(new GenericContainer<>("redis:8-alpine")
                .withExposedPorts(6379)
                .withCommand("redis-server", "--requirepass", password));
        return "redis://" + redis.getHost() + ":" + redis.getMappedPort(6379);
    }

    private static Map<String, String> datasource(PostgreSQLContainer postgres) {
        return new HashMap<>(Map.of(
                "quarkus.datasource.jdbc.url", postgres.getJdbcUrl(),
                "quarkus.datasource.username", postgres.getUsername(),
                "quarkus.datasource.password", postgres.getPassword()
        ));
    }

    private ServiceProcess launch(String name, Map<String, String> config) throws IOException {
        var process = new ServiceProcess(root.resolve(name), config);
        resources.push(process);
        return process;
    }

    private String startMarket() throws IOException {
        Path fixtures = root.resolve("parsing-service/src/test/resources/moex");
        String board = "/engines/stock/markets/bonds/boards/TQOB/securities/SU26238RMFS4.json";
        Map<String, String> routes = Map.of(
                "/iss/securities.json", "search_RU000A1038V6",
                "/iss/securities/SU26238RMFS4.json", "security_SU26238RMFS4",
                "/iss" + board, "board_SU26238RMFS4",
                "/iss/history" + board, "history_SU26238RMFS4",
                "/iss/securities/SU26238RMFS4/bondization.json", "bondization_SU26238RMFS4"
        );
        var responses = new HashMap<String, byte[]>();
        for (var entry : routes.entrySet()) {
            responses.put(entry.getKey(), Files.readAllBytes(fixtures.resolve(entry.getValue() + ".json")));
        }
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        resources.push(() -> server.stop(0));
        server.createContext("/iss/", exchange -> {
            try (exchange) {
                String query = exchange.getRequestURI().getQuery();
                if (query != null && query.contains("q=RU000A10DQA8")) {
                    try {
                        Thread.sleep(4000);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    return;
                }
                byte[] body = responses.get(exchange.getRequestURI().getPath());
                if (body == null) {
                    exchange.sendResponseHeaders(404, -1);
                    return;
                }
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
            }
        });
        server.start();
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @Override
    public void stop() {
        while (!resources.isEmpty()) {
            try {
                resources.pop().close();
            } catch (Exception e) {
                System.err.println("Cannot stop test resource: " + e);
            }
        }
    }
}
