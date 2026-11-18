package team.anonyms.stockcalculator.apigateway.session;

import io.quarkus.redis.datasource.ReactiveRedisDataSource;
import io.quarkus.redis.datasource.value.ReactiveValueCommands;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.UUID;

/**
 * Finds sessions created by the auth service. It stores the ID of a session user in Redis by the session ID.
 */
@ApplicationScoped
public class SessionResolver {
    private final ReactiveValueCommands<String, UUID> sessions;

    public SessionResolver(ReactiveRedisDataSource redisDataSource) {
        this.sessions = redisDataSource.value(UUID.class);
    }

    /**
     * @param sessionId value of the session cookie
     * @return ID of the session user, or {@code null} if the session has never existed or has expired
     */
    public Uni<UUID> findUserId(String sessionId) {
        return sessions.get(sessionId);
    }
}
