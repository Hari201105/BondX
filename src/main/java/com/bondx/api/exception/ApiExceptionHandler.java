package com.bondx.api.exception;

import com.bondx.api.dto.ApiErrorResponse;
import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.exc.InvalidFormatException;
import com.fasterxml.jackson.databind.exc.UnrecognizedPropertyException;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.time.Instant;
import java.util.Comparator;
import java.util.stream.Collectors;

/**
 * Translates JSON parsing, structural validation, domain validation, and unexpected failures
 * into structured {@link ApiErrorResponse} JSON payloads without leaking stack traces.
 */
@RestControllerAdvice
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class ApiExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiErrorResponse> handleMalformedJson(
            HttpMessageNotReadableException ex,
            HttpServletRequest request
    ) {
        String message = describeReadableFailure(ex);
        return build(HttpStatus.BAD_REQUEST, "MALFORMED_JSON", message, null, request);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiErrorResponse> handleBeanValidation(
            MethodArgumentNotValidException ex,
            HttpServletRequest request
    ) {
        String message = ex.getBindingResult().getFieldErrors().stream()
                .sorted(Comparator.comparing(FieldError::getField))
                .map(err -> err.getField() + ": " + err.getDefaultMessage())
                .collect(Collectors.joining("; "));
        if (message.isBlank()) {
            message = "Invalid request structure";
        }
        return build(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", message, null, request);
    }

    @ExceptionHandler(InvalidRequestStructureException.class)
    public ResponseEntity<ApiErrorResponse> handleInvalidStructure(
            InvalidRequestStructureException ex,
            HttpServletRequest request
    ) {
        return build(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", ex.getMessage(), ex.bondId(), request);
    }

    @ExceptionHandler({MissingServletRequestParameterException.class, MethodArgumentTypeMismatchException.class})
    public ResponseEntity<ApiErrorResponse> handleBadParameter(
            Exception ex,
            HttpServletRequest request
    ) {
        return build(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "Invalid request parameter", null, request);
    }

    @ExceptionHandler(DomainValidationFailureException.class)
    public ResponseEntity<ApiErrorResponse> handleDomainFailure(
            DomainValidationFailureException ex,
            HttpServletRequest request
    ) {
        return build(
                HttpStatus.UNPROCESSABLE_ENTITY,
                ex.errorCode().name(),
                ex.getMessage(),
                ex.bondId(),
                request
        );
    }

    @ExceptionHandler(UnexpectedCalculationFailureException.class)
    public ResponseEntity<ApiErrorResponse> handleUnexpectedCalculationFailure(
            UnexpectedCalculationFailureException ex,
            HttpServletRequest request
    ) {
        log.error("Unexpected calculation failure on {} bondId={}: {}",
                request.getRequestURI(), ex.bondId(), ex.getMessage());
        return build(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "INTERNAL_ERROR",
                "An unexpected internal calculation error occurred",
                ex.bondId(),
                request
        );
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiErrorResponse> handleUnexpectedException(
            Exception ex,
            HttpServletRequest request
    ) {
        log.error("Unhandled REST exception on {}", request.getRequestURI(), ex);
        return build(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "INTERNAL_ERROR",
                "An unexpected internal error occurred",
                null,
                request
        );
    }

    private static ResponseEntity<ApiErrorResponse> build(
            HttpStatus status,
            String errorCode,
            String message,
            String bondId,
            HttpServletRequest request
    ) {
        String normalizedBondId = (bondId != null && !bondId.isBlank()) ? bondId : null;
        return ResponseEntity.status(status).body(new ApiErrorResponse(
                Instant.now(),
                status.value(),
                errorCode,
                message,
                normalizedBondId,
                request.getRequestURI()
        ));
    }

    private static String describeReadableFailure(HttpMessageNotReadableException ex) {
        Throwable cause = ex.getCause();
        if (cause instanceof UnrecognizedPropertyException unrecognized) {
            return "Unknown JSON field '" + unrecognized.getPropertyName() + "'";
        }
        if (cause instanceof InvalidFormatException invalidFormat) {
            String field = extractFieldPath(invalidFormat);
            return field != null
                    ? "Invalid value format for field '" + field + "'"
                    : "Invalid JSON value format";
        }
        if (cause instanceof JsonMappingException mappingEx) {
            String field = extractFieldPath(mappingEx);
            return field != null
                    ? "Invalid JSON mapping for field '" + field + "'"
                    : "Malformed or incompatible JSON payload";
        }
        return "Malformed JSON request body";
    }

    private static String extractFieldPath(JsonMappingException ex) {
        if (ex.getPath() == null || ex.getPath().isEmpty()) {
            return null;
        }
        return ex.getPath().stream()
                .map(ref -> ref.getFieldName() != null ? ref.getFieldName() : "[" + ref.getIndex() + "]")
                .collect(Collectors.joining("."));
    }
}
