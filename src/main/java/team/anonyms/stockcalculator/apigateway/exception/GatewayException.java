package team.anonyms.stockcalculator.apigateway.exception;

import lombok.Getter;

/**
 * A request cannot be proxied; the gateway answers it itself with {@link #getStatus()} and {@link #getErrorMessage()}
 */
@Getter
public class GatewayException extends RuntimeException {
    private static final String LOG_IN = "please, log in, then resend request again";
    private static final String RETRY_LATER = "please, resend request later";

    private final int status;
    private final ErrorMessage errorMessage;

    private GatewayException(int status, ErrorMessage errorMessage, Throwable cause) {
        super(errorMessage.message(), cause);
        this.status = status;
        this.errorMessage = errorMessage;
    }

    public static GatewayException missingSession() {
        return new GatewayException(401, new ErrorMessage("Value of session cookie is null", LOG_IN), null);
    }

    public static GatewayException invalidSession() {
        return new GatewayException(
                401,
                new ErrorMessage("Session is not valid. It has never existed or has expired recently", LOG_IN),
                null
        );
    }

    public static GatewayException sessionStoreUnavailable(Throwable cause) {
        return new GatewayException(503, new ErrorMessage("Session cannot be checked now", RETRY_LATER), cause);
    }

    public static GatewayException serviceUnavailable(String service, Throwable cause) {
        return new GatewayException(
                502,
                new ErrorMessage("Service is unavailable; service=" + service, RETRY_LATER),
                cause
        );
    }

    public static GatewayException serviceTimeout(String service, Throwable cause) {
        return new GatewayException(
                504,
                new ErrorMessage("Service has not responded in time; service=" + service, RETRY_LATER),
                cause
        );
    }

    public static GatewayException badRequest(String message) {
        return new GatewayException(400, new ErrorMessage(message, "please, fix the request"), null);
    }

    public static GatewayException routeNotFound(String method, String path) {
        return new GatewayException(
                404,
                new ErrorMessage(
                        "No route for the request; method=" + method + "; path=" + path,
                        "please, check the path and the method of the request"
                ),
                null
        );
    }
}
