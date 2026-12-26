package team.anonyms.stockcalculator.apigateway.exception;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.*;

class GatewayExceptionTest {
    @ParameterizedTest
    @CsvSource({
            "400, not valid",
            "401, not authorized",
            "403, forbidden",
            "404, not found",
            "405, not allowed",
            "409, conflicts",
            "415, contentType=text/plain",
            "422, rejected",
            "503, failed"
    })
    void preservesStatusAndExplainsNonJsonErrors(int status, String reason) {
        var failure = GatewayException.serviceError(status, "risk", "PUT", "/scenario", "text/plain");
        var error = failure.getErrorMessage();

        assertEquals(status, failure.getStatus());
        assertTrue(error.message().contains(reason));
        assertTrue(error.message().contains("method=PUT"));
        assertTrue(error.message().contains("path=/scenario"));
        assertTrue(error.message().contains("service=risk"));
        assertFalse(error.probableSolution().isBlank());
    }
}
