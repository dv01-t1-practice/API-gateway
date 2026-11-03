package team.anonyms.stockcalculator.apigateway.exception;

import lombok.extern.slf4j.Slf4j;
import org.jboss.resteasy.reactive.RestResponse;
import org.jboss.resteasy.reactive.server.ServerExceptionMapper;

@Slf4j
@SuppressWarnings(value = {"unused"})
public class GlobalExceptionHandler {
    @ServerExceptionMapper
    public RestResponse<ErrorMessage> handleIllegalSessionIdException(IllegalSessionIdException e) {
        log.atError()
                .setMessage(e.getMessage())
                .log();

        return RestResponse.ResponseBuilder.create(
                RestResponse.Status.UNAUTHORIZED,
                new ErrorMessage(
                        "Value of session cookie is null",
                        "please, log in, then resend request again"
                )
        ).build();
    }

    public RestResponse<ErrorMessage> handleNotValidSessionException(NotValidSessionException e) {
        log.atError()
                .setMessage(e.getMessage())
                .log();

        return RestResponse.ResponseBuilder.create(
                RestResponse.Status.UNAUTHORIZED,
                new ErrorMessage(
                        "Session is not valid. It has never existed or has expired recently",
                        "please, log in, then resend request again"
                )
        ).build();
    }
}
