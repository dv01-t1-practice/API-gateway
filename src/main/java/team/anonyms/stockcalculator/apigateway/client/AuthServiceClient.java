package team.anonyms.stockcalculator.apigateway.client;

import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.eclipse.microprofile.rest.client.inject.RegisterRestClient;

import java.util.UUID;

@RegisterRestClient(configKey = "auth-service")
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
public interface AuthServiceClient {
    @POST
    @Path("/auth")
    Response login(String body);

    @GET
    @Path("/user")
    Response me(@HeaderParam("X-User-Id") UUID userId);

    @POST
    @Path("/user")
    Response register(String body);

    @PUT
    @Path("/user/email")
    Response updateEmail(@HeaderParam("X-User-Id") UUID userId, String body);

    @POST
    @Path("/verification/send-email-code")
    Response sendEmailCode(@HeaderParam("X-User-Id") UUID userId);

    @POST
    @Path("/verification/email")
    Response verifyEmail(@HeaderParam("X-User-Id") UUID userId, String body);
}
