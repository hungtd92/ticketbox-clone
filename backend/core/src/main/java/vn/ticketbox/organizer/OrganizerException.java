package vn.ticketbox.organizer;

import org.springframework.http.HttpStatus;
import vn.ticketbox.platform.error.BusinessException;

final class OrganizerException extends BusinessException {
    OrganizerException(HttpStatus status, String code, String detail) {
        super(status, code, detail);
    }
}
