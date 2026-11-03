package team.anonyms.stockcalculator.apigateway.controller;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import lombok.extern.slf4j.Slf4j;
import org.jboss.resteasy.reactive.ResponseStatus;

@Slf4j
@Path("/")
public class ApiGatewayController {
    @GET
    @Path("/health")
    @ResponseStatus(200)
    public void health() {}
}
