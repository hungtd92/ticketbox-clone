package vn.ticketbox;

import org.springframework.boot.actuate.health.HealthEndpoint;
import org.springframework.boot.actuate.health.Status;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestController;
import vn.ticketbox.api.HealthzApi;

@RestController
class HealthController implements HealthzApi {

    private final HealthEndpoint actuator;

    HealthController(HealthEndpoint actuator) {
        this.actuator = actuator;
    }

    @Override
    public ResponseEntity<Void> getHealth() {
        if (Status.UP.equals(actuator.health().getStatus())) {
            return ResponseEntity.ok()
                    .header("X-App-Version", System.getenv().getOrDefault("APP_VERSION", "dev"))
                    .build();
        }
        throw new BackendUnavailableException();
    }

    // The generated success signature is bodyless. The failure uses the contract's Problem.
    @ExceptionHandler(BackendUnavailableException.class)
    ResponseEntity<ProblemDetail> backendUnavailable() {
        var status = HttpStatus.SERVICE_UNAVAILABLE;
        var problem = ProblemDetail.forStatus(status);
        problem.setProperty("code", "backend_unavailable");
        return ResponseEntity.status(status)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(problem);
    }

    private static final class BackendUnavailableException extends RuntimeException {}
}
