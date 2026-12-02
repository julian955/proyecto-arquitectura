package ar.edu.uch.ai;

import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.http.*;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.*;
import java.util.Map;

@RestControllerAdvice
class ApiExceptionHandler {
    private final MeterRegistry meters;
    ApiExceptionHandler(MeterRegistry meters) { this.meters = meters; }
    @ExceptionHandler(AiFailure.class)
    ResponseEntity<?> failure(AiFailure e) {
        meters.counter("ai.chat.errors", "code", e.code).increment();
        return ResponseEntity.status(e.status).body(Map.of("code", e.code, "message", e.getMessage()));
    }
    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<?> invalid() { return failure(AiFailure.invalid()); }
    @ExceptionHandler(Exception.class)
    ResponseEntity<?> unexpected() { return failure(AiFailure.unavailable()); }
}
