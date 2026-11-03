package team.anonyms.stockcalculator.apigateway.controller;

import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.eclipse.microprofile.rest.client.inject.RestClient;
import team.anonyms.stockcalculator.apigateway.client.AuthServiceClient;
import team.anonyms.stockcalculator.apigateway.service.RedisService;

@Slf4j
@RequiredArgsConstructor
@Path("/auth")
public class AuthServiceController {
    @RestClient
    private final AuthServiceClient authServiceClient;
    private final RedisService redisService;

    @Consumes(MediaType.APPLICATION_JSON)
    @POST
    @Path("/registration")
    public Response register(String body) {
        return authServiceClient.register(body);
    }

    @Consumes(MediaType.APPLICATION_JSON)
    @POST
    @Path("/login")
    public Response login(String body) {
        return authServiceClient.login(body);
    }

    @GET
    @Path("/me")
    public Response me(@CookieParam("session") String sessionId) {
        return authServiceClient.me(redisService.findUserIdBySessionId(sessionId));
    }

    @PUT
    @Path("/email")
    public Response updateEmail(@CookieParam("session") String sessionId, String body) {
        return authServiceClient.updateEmail(redisService.findUserIdBySessionId(sessionId), body);
    }

    @POST
    @Path("/send-email-code")
    public Response sendEmailCode(@CookieParam("session") String sessionId) {
        return authServiceClient.sendEmailCode(redisService.findUserIdBySessionId(sessionId));
    }

    @POST
    @Path("/verify")
    public Response verify(@CookieParam("session") String sessionId, String body) {
        return authServiceClient.verifyEmail(redisService.findUserIdBySessionId(sessionId), body);
    }
}
