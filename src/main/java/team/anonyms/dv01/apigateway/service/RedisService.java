package team.anonyms.dv01.apigateway.service;

import jakarta.enterprise.context.ApplicationScoped;
import lombok.RequiredArgsConstructor;
import team.anonyms.dv01.apigateway.repository.RedisRepository;

import java.util.UUID;

@RequiredArgsConstructor
@ApplicationScoped
public class RedisService {
    private final RedisRepository redisRepository;

    public UUID findUserIdBySessionId(String sessionId) {
        return redisRepository.findUserIdBySessionId(sessionId);
    }
}
