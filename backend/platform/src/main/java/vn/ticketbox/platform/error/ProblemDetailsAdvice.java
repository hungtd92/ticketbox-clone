package vn.ticketbox.platform.error;

import io.lettuce.core.RedisCommandTimeoutException;
import io.lettuce.core.RedisConnectionException;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import java.net.URI;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import vn.ticketbox.platform.observability.MetricNames;

@RestControllerAdvice
public class ProblemDetailsAdvice extends ResponseEntityExceptionHandler {
    private final MeterRegistry metrics;

    public ProblemDetailsAdvice(MeterRegistry metrics) {
        this.metrics = metrics;
    }

    private void count(String code) {
        metrics.counter(MetricNames.PROBLEM, "code", code).increment();
    }

    @ExceptionHandler(BusinessException.class)
    ResponseEntity<ProblemDetail> handleBusinessException(
            BusinessException exception, HttpServletRequest request) {
        ProblemDetail problem =
                ProblemDetail.forStatusAndDetail(exception.status(), exception.getMessage());
        problem.setInstance(URI.create(request.getRequestURI()));
        exception.properties().forEach(problem::setProperty);
        problem.setProperty("code", exception.code());
        count(exception.code());
        var response =
                ResponseEntity.status(exception.status())
                        .contentType(MediaType.APPLICATION_PROBLEM_JSON);
        int retryAfter = exception.retryAfterSeconds();
        if (retryAfter > 0) {
            problem.setProperty("retryAfterSeconds", retryAfter);
            response.header(HttpHeaders.RETRY_AFTER, Integer.toString(retryAfter));
        }
        return response.body(problem);
    }

    @ExceptionHandler({
        RedisConnectionFailureException.class,
        QueryTimeoutException.class,
        RedisConnectionException.class,
        RedisCommandTimeoutException.class
    })
    ResponseEntity<ProblemDetail> handleDependencyUnavailable(HttpServletRequest request) {
        String code = "service_unavailable";
        int retryAfterSeconds = 5;
        var problem =
                ProblemDetail.forStatusAndDetail(
                        HttpStatus.SERVICE_UNAVAILABLE,
                        "A required service is temporarily unavailable.");
        problem.setInstance(URI.create(request.getRequestURI()));
        problem.setProperty("code", code);
        problem.setProperty("retryAfterSeconds", retryAfterSeconds);
        count(code);
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .header(HttpHeaders.RETRY_AFTER, Integer.toString(retryAfterSeconds))
                .body(problem);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    ResponseEntity<ProblemDetail> handleConstraintViolation(
            ConstraintViolationException exception, HttpServletRequest request) {
        var problem =
                ProblemDetail.forStatusAndDetail(
                        HttpStatus.BAD_REQUEST, "Invalid request parameters.");
        problem.setInstance(URI.create(request.getRequestURI()));
        problem.setProperty("code", "http_400");
        count("http_400");
        return ResponseEntity.badRequest()
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(problem);
    }

    @Override
    protected ResponseEntity<Object> handleMaxUploadSizeExceededException(
            MaxUploadSizeExceededException exception,
            HttpHeaders headers,
            HttpStatusCode status,
            WebRequest request) {
        var problem =
                ProblemDetail.forStatusAndDetail(
                        HttpStatus.BAD_REQUEST, "The uploaded file exceeds the permitted size.");
        problem.setProperty("code", "upload_invalid");
        count("upload_invalid");
        return ResponseEntity.badRequest()
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(problem);
    }

    @Override
    protected ResponseEntity<Object> createResponseEntity(
            Object body, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        if (body instanceof ProblemDetail problem) {
            problem.setProperty("code", "http_" + status.value());
            count("http_" + status.value());
        }
        return super.createResponseEntity(body, headers, status, request);
    }
}
