package team.anonyms.stockcalculator.apigateway.route;

import io.vertx.core.http.HttpHeaders;
import io.vertx.core.http.HttpServerResponse;
import io.vertx.core.json.JsonObject;
import team.anonyms.stockcalculator.apigateway.exception.ErrorMessage;
import team.anonyms.stockcalculator.apigateway.exception.GatewayException;

/**
 * Answers requests the gateway rejects with {@link ErrorMessage} as JSON
 */
final class ErrorResponses {
    private ErrorResponses() {}

    static void send(HttpServerResponse response, GatewayException exception) {
        ErrorMessage errorMessage = exception.getErrorMessage();

        response.setStatusCode(exception.getStatus())
                .putHeader(HttpHeaders.CONTENT_TYPE, "application/json")
                .end(
                        new JsonObject()
                                .put("message", errorMessage.message())
                                .put("probableSolution", errorMessage.probableSolution())
                                .encode()
                );
    }
}
