package com.onfilm.apodbackend.exception;

import com.onfilm.apodbackend.dto.ErrorResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ServerWebExchange;

import java.time.LocalDateTime;
import java.util.NoSuchElementException;

/**
 * Global exception handler translating domain exceptions to structured HTTP responses.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    /**
     * Handles validation errors as HTTP 400.
     *
     * @param ex       The thrown exception.
     * @param exchange Current web exchange.
     * @return HTTP 400 error payload.
     */
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ErrorResponse> handleBadRequest(IllegalArgumentException ex, ServerWebExchange exchange) {
        return build(HttpStatus.BAD_REQUEST, "Bad Request", ex.getMessage(), exchange);
    }

    /**
     * Handles conflict errors (e.g., duplicate email) as HTTP 409.
     *
     * @param ex       The thrown exception.
     * @param exchange Current web exchange.
     * @return HTTP 409 error payload.
     */
    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<ErrorResponse> handleConflict(IllegalStateException ex, ServerWebExchange exchange) {
        return build(HttpStatus.CONFLICT, "Conflict", ex.getMessage(), exchange);
    }

    /**
     * Handles authentication errors as HTTP 401.
     *
     * @param ex       The thrown exception.
     * @param exchange Current web exchange.
     * @return HTTP 401 error payload.
     */
    @ExceptionHandler(SecurityException.class)
    public ResponseEntity<ErrorResponse> handleUnauthorized(SecurityException ex, ServerWebExchange exchange) {
        return build(HttpStatus.UNAUTHORIZED, "Unauthorized", ex.getMessage(), exchange);
    }

    /**
     * Handles missing resources as HTTP 404.
     *
     * @param ex       The thrown exception.
     * @param exchange Current web exchange.
     * @return HTTP 404 error payload.
     */
    @ExceptionHandler(NoSuchElementException.class)
    public ResponseEntity<ErrorResponse> handleNotFound(NoSuchElementException ex, ServerWebExchange exchange) {
        return build(HttpStatus.NOT_FOUND, "Not Found", ex.getMessage(), exchange);
    }

    /**
     * Handles NASA API failures as HTTP 500.
     *
     * @param ex       The thrown exception.
     * @param exchange Current web exchange.
     * @return HTTP 500 error payload.
     */
    @ExceptionHandler(NasaApiCallException.class)
    public ResponseEntity<ErrorResponse> handleNasaApiCallException(NasaApiCallException ex, ServerWebExchange exchange) {
        return build(HttpStatus.INTERNAL_SERVER_ERROR, "NASA API Error", ex.getMessage(), exchange);
    }

    /**
     * Handles unexpected exceptions as HTTP 500.
     *
     * @param ex       The thrown exception.
     * @param exchange Current web exchange.
     * @return HTTP 500 error payload.
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleGenericException(Exception ex, ServerWebExchange exchange) {
        return build(HttpStatus.INTERNAL_SERVER_ERROR, "Internal Server Error", ex.getMessage(), exchange);
    }

    /**
     * Builds a standardized {@link ErrorResponse}.
     *
     * @param status   HTTP status.
     * @param error    Short error label.
     * @param message  Detail message.
     * @param exchange Current web exchange.
     * @return Response entity containing the error body.
     */
    private ResponseEntity<ErrorResponse> build(HttpStatus status, String error, String message, ServerWebExchange exchange) {
        ErrorResponse body = new ErrorResponse(
                LocalDateTime.now(),
                status.value(),
                error,
                message,
                exchange.getRequest().getPath().value()
        );
        return new ResponseEntity<>(body, status);
    }
}
