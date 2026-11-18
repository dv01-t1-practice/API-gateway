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

    public static GatewayException methodNotAllowed(String method, String path) {
        return new GatewayException(
                405,
                new ErrorMessage(
                        "Method is not allowed for the path; method=" + method + "; path=" + path,
                        "please, check the method of the request"
                ),
                null
        );
    }

    /**
     * The service has answered with an error without a JSON body, e.g. with an HTML page of Quarkus or an empty body.
     * The status of the service is kept.
     *
     * @param contentType Content-Type of the request, which is reported for 415
     */
    public static GatewayException serviceError(
            int status,
            String service,
            String method,
            String path,
            String contentType
    ) {
        String request = "method=" + method + "; path=" + path + "; service=" + service;

        ErrorMessage errorMessage = switch (status) {
            case 400 -> new ErrorMessage(
                    "Request is not valid; " + request,
                    "please, check the body and the parameters of the request"
            );
            case 401 -> new ErrorMessage("Request is not authorized by the service; " + request, LOG_IN);
            case 403 -> new ErrorMessage(
                    "Access to the resource is forbidden; " + request,
                    "you do not have access to that resource"
            );
            case 404 -> new ErrorMessage(
                    "Resource is not found; " + request,
                    "please, check the path, the method and the IDs of the request"
            );
            case 405 -> new ErrorMessage(
                    "Method is not allowed for the path; " + request,
                    "please, check the method of the request"
            );
            case 409 -> new ErrorMessage(
                    "Request conflicts with the current state of the resource; " + request,
                    "please, reload the resource, then resend request again"
            );
            case 415 -> new ErrorMessage(
                    "Content-Type of the request is not supported; contentType=" + contentType + "; " + request,
                    "please, send the body as JSON with Content-Type: application/json"
            );
            default -> status >= 500
                    ? new ErrorMessage(
                            "Service has failed to handle the request; status=" + status + "; " + request,
                            RETRY_LATER
                    )
                    : new ErrorMessage(
                            "Request is rejected by the service; status=" + status + "; " + request,
                            "please, check the request"
                    );
        };

        return new GatewayException(status, errorMessage, null);
    }
}
