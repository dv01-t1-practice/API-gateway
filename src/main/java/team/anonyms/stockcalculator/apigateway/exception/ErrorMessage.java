package team.anonyms.stockcalculator.apigateway.exception;

public record ErrorMessage(
        String message,
        String probableSolution
) {
}
