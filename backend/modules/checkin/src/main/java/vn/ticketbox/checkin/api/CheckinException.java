package vn.ticketbox.checkin.api;

import org.springframework.http.HttpStatus;
import vn.ticketbox.platform.error.BusinessException;

public final class CheckinException extends BusinessException {
    public CheckinException(HttpStatus status, String code, String detail) {
        super(status, code, detail);
    }
}
