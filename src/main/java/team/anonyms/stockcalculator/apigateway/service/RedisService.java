package team.anonyms.stockcalculator.apigateway.service;

import jakarta.enterprise.context.ApplicationScoped;
import lombok.RequiredArgsConstructor;
import team.anonyms.stockcalculator.apigateway.repository.RedisRepository;

import java.util.UUID;

@RequiredArgsConstructor
@ApplicationScoped
public class RedisService {
    private final RedisRepository redisRepository;

    public UUID findUserIdBySessionId(String sessionId) {
        return redisRepository.findUserIdBySessionId(sessionId);
    }
}
