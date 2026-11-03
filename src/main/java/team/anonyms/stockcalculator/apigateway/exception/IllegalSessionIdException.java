package team.anonyms.stockcalculator.apigateway.exception;

public class IllegalSessionIdException extends RuntimeException {
    public IllegalSessionIdException(String message) {
        super(message);
    }
}
