package vn.ticketbox.queue.api;

import org.springframework.http.HttpStatus;
import vn.ticketbox.platform.error.BusinessException;

public final class QueueException extends BusinessException {
    private QueueException(HttpStatus status, String code, String detail) {
        super(status, code, detail);
    }

    public static QueueException notOpen() {
        return new QueueException(HttpStatus.CONFLICT, "queue_not_open", "Phòng chờ chưa mở.");
    }

    public static QueueException notFound() {
        return new QueueException(
                HttpStatus.NOT_FOUND, "queue_not_found", "Không tìm thấy lượt chờ.");
    }
}
