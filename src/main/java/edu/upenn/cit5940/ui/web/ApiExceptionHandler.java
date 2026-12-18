package edu.upenn.cit5940.ui.web;

import edu.upenn.cit5940.logging.AppLogger;
import edu.upenn.cit5940.processor.InvalidInputException;
import edu.upenn.cit5940.ui.NewsSearchController;
import edu.upenn.cit5940.ui.web.ApiDtos.ApiError;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/**
 * Turns exceptions from the controller into JSON error bodies with the right
 * HTTP status, and logs each one through the CLI's AppLogger.
 */
@RestControllerAdvice(assignableTypes = NewsSearchController.class)
public class ApiExceptionHandler {

    private final AppLogger log;

    public ApiExceptionHandler(AppLogger log) {
        this.log = log;
    }

    /** Validation failures from the processor tier (bad date, bad period, start after end...). */
    @ExceptionHandler(InvalidInputException.class)
    public ResponseEntity<ApiError> invalidInput(InvalidInputException e) {
        log.warn("Invalid request: " + e.getMessage());
        return error(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    /** Problems the controller detects itself (blank query, unknown article id...). */
    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ApiError> api(ApiException e) {
        log.warn("Request rejected (" + e.getStatus().value() + "): " + e.getMessage());
        return error(e.getStatus(), e.getMessage());
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ApiError> missingParam(MissingServletRequestParameterException e) {
        String msg = "Error: Missing required parameter '" + e.getParameterName() + "'.";
        log.warn(msg);
        return error(HttpStatus.BAD_REQUEST, msg);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiError> typeMismatch(MethodArgumentTypeMismatchException e) {
        String msg = "Error: Invalid value '" + e.getValue() + "' for parameter '" + e.getName() + "'.";
        log.warn(msg);
        return error(HttpStatus.BAD_REQUEST, msg);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> unexpected(Exception e) {
        log.error("Unexpected error handling request", e);
        return error(HttpStatus.INTERNAL_SERVER_ERROR, "Something went wrong on the server. Please try again.");
    }

    private static ResponseEntity<ApiError> error(HttpStatus status, String message) {
        return ResponseEntity.status(status)
                .body(new ApiError(status.value(), status.getReasonPhrase(), message));
    }
}
