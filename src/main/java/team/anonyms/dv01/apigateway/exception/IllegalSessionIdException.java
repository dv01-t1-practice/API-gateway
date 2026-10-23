package team.anonyms.dv01.apigateway.exception;

public class IllegalSessionIdException extends RuntimeException {
    public IllegalSessionIdException(String message) {
        super(message);
    }
}
