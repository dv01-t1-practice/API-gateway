package team.anonyms.dv01.apigateway.exception;

public class NotValidSessionException extends RuntimeException {
    public NotValidSessionException(String message) {
        super(message);
    }
}
