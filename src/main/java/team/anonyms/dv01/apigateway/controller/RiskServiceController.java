package team.anonyms.dv01.apigateway.controller;

import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.jboss.resteasy.reactive.RestPath;
import org.jboss.resteasy.reactive.RestQuery;
import team.anonyms.dv01.apigateway.client.RiskServiceClient;
import team.anonyms.dv01.apigateway.service.RedisService;

import java.util.UUID;

@Slf4j
@RequiredArgsConstructor
@Path("/")
public class RiskServiceController {
    @RestClient
    private final RiskServiceClient riskServiceClient;
    private final RedisService redisService;

    @Consumes(MediaType.APPLICATION_JSON)
    @GET
    @Path("/scenario")
    public Response getPaginatedScenarios(
            @CookieParam("session") String sessionId,
            @RestQuery int page,
            @RestQuery int size
    ) {
        return riskServiceClient.getPaginatedScenarios(redisService.findUserIdBySessionId(sessionId), page, size);
    }

    @Consumes(MediaType.APPLICATION_JSON)
    @POST
    @Path("/scenario")
    public Response createScenario(@CookieParam("session") String sessionId, String body) {
        return riskServiceClient.createScenario(redisService.findUserIdBySessionId(sessionId), body);
    }

    @Consumes(MediaType.APPLICATION_JSON)
    @PUT
    @Path("/scenario")
    public Response updateScenario(@CookieParam("session") String sessionId, String body) {
        return riskServiceClient.updateScenario(redisService.findUserIdBySessionId(sessionId), body);
    }

    @Consumes(MediaType.APPLICATION_JSON)
    @DELETE
    @Path("/scenario")
    public Response deleteScenario(@CookieParam("session") String sessionId, @RestQuery UUID scenarioId) {
        return riskServiceClient.deleteScenario(redisService.findUserIdBySessionId(sessionId), scenarioId);
    }

    @Consumes(MediaType.APPLICATION_JSON)
    @GET
    @Path("/hypothetical-trade")
    public Response getAllHypotheticalTradesByScenarioId(
            @CookieParam("session") String sessionId,
            @RestQuery UUID scenarioId
    ) {
        return riskServiceClient.getAllHypotheticalTradesByScenarioId(
                redisService.findUserIdBySessionId(sessionId),
                scenarioId
        );
    }

    @Consumes(MediaType.APPLICATION_JSON)
    @GET
    @Path("/hypothetical-trade/result")
    public Response getAllHypotheticalTradeResultsByScenarioId(
            @CookieParam("session") String sessionId,
            @RestQuery UUID scenarioId
    ) {
        return riskServiceClient.getAllHypotheticalTradeResultsByScenarioId(
                redisService.findUserIdBySessionId(sessionId),
                scenarioId
        );
    }

    @Consumes(MediaType.APPLICATION_JSON)
    @POST
    @Path("/hypothetical-trade")
    public Response createHypotheticalTrade(
            @CookieParam("session") String sessionId,
            @RestQuery UUID scenarioId,
            String body
    ) {
        return riskServiceClient.createHypotheticalTrade(
                redisService.findUserIdBySessionId(sessionId),
                scenarioId,
                body
        );
    }

    @Consumes(MediaType.APPLICATION_JSON)
    @PUT
    @Path("/hypothetical-trade")
    public Response updateHypotheticalTrade(@CookieParam("session") String sessionId, String body) {
        return riskServiceClient.updateHypotheticalTrade(redisService.findUserIdBySessionId(sessionId), body);
    }

    @Consumes(MediaType.APPLICATION_JSON)
    @DELETE
    @Path("/hypothetical-trade")
    public Response deleteHypotheticalTrade(
            @CookieParam("session") String sessionId,
            @RestQuery UUID hypotheticalTradeId
    ) {
        return riskServiceClient.deleteHypotheticalTrade(
                redisService.findUserIdBySessionId(sessionId),
                hypotheticalTradeId
        );
    }

    @Consumes(MediaType.APPLICATION_JSON)
    @POST
    @Path("/calculator/{hypotheticalTradeId}")
    public Response calculateRiskMetric(@CookieParam("session") String sessionId, @RestPath UUID hypotheticalTradeId) {
        return riskServiceClient.calculateRiskMetric(
                redisService.findUserIdBySessionId(sessionId),
                hypotheticalTradeId
        );
    }
}
