package team.anonyms.stockcalculator.apigateway.client;

import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.eclipse.microprofile.rest.client.inject.RegisterRestClient;
import org.jboss.resteasy.reactive.RestPath;
import org.jboss.resteasy.reactive.RestQuery;

import java.util.UUID;

@RegisterRestClient(configKey = "risk-service")
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
public interface RiskServiceClient {
    @GET
    @Path("/scenario")
    Response getPaginatedScenarios(
            @HeaderParam("X-User-Id") UUID userId,
            @RestQuery int page,
            @RestQuery int size
    );

    @POST
    @Path("/scenario")
    Response createScenario(@HeaderParam("X-User-Id") UUID userId, String body);

    @PUT
    @Path("/scenario")
    Response updateScenario(@HeaderParam("X-User-Id") UUID userId, String body);

    @DELETE
    @Path("/scenario")
    Response deleteScenario(@HeaderParam("X-User-Id") UUID userId, @RestQuery UUID scenarioId);

    @GET
    @Path("/hypothetical-trade")
    Response getAllHypotheticalTradesByScenarioId(@HeaderParam("X-User-Id") UUID userId, @RestQuery UUID scenarioId);

    @POST
    @Path("/hypothetical-trade")
    Response createHypotheticalTrade(@HeaderParam("X-User-Id") UUID userId, @RestQuery UUID scenarioId, String body);

    @PUT
    @Path("/hypothetical-trade")
    Response updateHypotheticalTrade(@HeaderParam("X-User-Id") UUID userId, String body);

    @DELETE
    @Path("/hypothetical-trade")
    Response deleteHypotheticalTrade(@HeaderParam("X-User-Id") UUID userId, @RestQuery UUID hypotheticalTradeId);

    @GET
    @Path("/calculator/result/risk-metric/hypothetical-trade/{hypotheticalTradeId}")
    Response getCalculatedResultsForHypotheticalTrade(
            @HeaderParam("X-User-Id") UUID userId,
            @RestPath UUID hypotheticalTradeId
    );

    @GET
    @Path("calculator/result/risk-metric/scenario/{scenarioId}")
    Response getCalculatedResultsForScenario(@HeaderParam("X-User-Id") UUID userId, @RestPath UUID scenarioId);

    @POST
    @Path("/calculator/hypotheticalTrade")
    Response calculateRiskMetricsForHypotheticalTrade(@HeaderParam("X-User-Id") UUID userId, String body);

    @POST
    @Path("/calculator/scenario")
    Response calculateRiskMetricsForScenario(@HeaderParam("X-User-Id") UUID userId, String body);

    @PUT
    @Path("/risk-metric")
    Response updateRiskMetricsForHypotheticalTrade(
            @HeaderParam("X-User-Id") UUID userId,
            @RestQuery UUID hypotheticalTradeId,
            String body
    );
}
