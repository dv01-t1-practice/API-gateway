package team.anonyms.dv01.apigateway.exception;

public record ErrorMessage(
        String message,
        String probableSolution
) {
}
