package vn.ticketbox.platform.error;

import java.util.Map;
import org.springframework.http.HttpStatus;

public abstract class BusinessException extends RuntimeException {
    private final HttpStatus status;
    private final String code;

    protected BusinessException(HttpStatus status, String code, String publicDetail) {
        super(publicDetail);
        this.status = status;
        this.code = code;
    }

    public HttpStatus status() {
        return status;
    }

    public int retryAfterSeconds() {
        return 0;
    }

    public Map<String, Object> properties() {
        return Map.of();
    }

    public String code() {
        return code;
    }
}
