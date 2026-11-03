package team.anonyms.stockcalculator.apigateway.repository;

import io.quarkus.redis.datasource.RedisDataSource;
import jakarta.enterprise.context.ApplicationScoped;
import lombok.RequiredArgsConstructor;
import team.anonyms.stockcalculator.apigateway.exception.IllegalSessionIdException;
import team.anonyms.stockcalculator.apigateway.exception.NotValidSessionException;

import java.util.UUID;

@RequiredArgsConstructor
@ApplicationScoped
public class RedisRepository {
    private final RedisDataSource redisDataSource;

    public UUID findUserIdBySessionId(String sessionId) {
        if (sessionId == null) {
            throw new IllegalSessionIdException("Provided sessionId is null");
        }

        UUID userId = redisDataSource.value(UUID.class).get(sessionId);

        if (userId == null) {
            throw new NotValidSessionException("Session doesn't exist or is expired");
        }

        return userId;
    }
}
