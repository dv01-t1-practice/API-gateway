package team.anonyms.stockcalculator.apigateway.exception;

public class NotValidSessionException extends RuntimeException {
    public NotValidSessionException(String message) {
        super(message);
    }
}
