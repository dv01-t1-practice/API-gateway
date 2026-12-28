package team.anonyms.stockcalculator.apigateway.route;

import org.testcontainers.containers.GenericContainer;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class RedisGatewayResource extends EchoServiceResource {
    private final String password = UUID.randomUUID().toString();
    private final GenericContainer<?> redis = new GenericContainer<>("redis:8-alpine")
            .withExposedPorts(6379)
            .withCommand("redis-server", "--requirepass", password);

    @Override
    public Map<String, String> start() {
        try {
            redis.start();
            Map<String, String> config = new HashMap<>(super.start());
            config.put("gateway.services.parsing-service", config.get("gateway.services.risk-service"));
            config.put("gateway.response-timeout", "2S");
            config.put("quarkus.redis.hosts", "redis://" + redis.getHost() + ":" + redis.getMappedPort(6379));
            config.put("quarkus.redis.password", password);
            return config;
        } catch (RuntimeException e) {
            stop();
            throw e;
        }
    }

    @Override
    public void stop() {
        try {
            super.stop();
        } finally {
            redis.stop();
        }
    }
}
