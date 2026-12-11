package br.com.fiap.vehiclecore.exception;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record ErrorResponse(String error, String message, List<FieldError> details, Instant timestamp) {

    public record FieldError(String field, String message) {
    }

    public static ErrorResponse of(String error, String message) {
        return new ErrorResponse(error, message, List.of(), Instant.now());
    }

    public static ErrorResponse of(String error, String message, List<FieldError> details) {
        return new ErrorResponse(error, message, details, Instant.now());
    }
}
