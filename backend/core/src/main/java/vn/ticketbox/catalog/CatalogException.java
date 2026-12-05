package vn.ticketbox.catalog;

import org.springframework.http.HttpStatus;
import vn.ticketbox.platform.error.BusinessException;

final class CatalogException extends BusinessException {
    CatalogException(HttpStatus status, String code, String detail) {
        super(status, code, detail);
    }

    static CatalogException invalidUpload() {
        return new CatalogException(
                HttpStatus.BAD_REQUEST,
                "upload_invalid",
                "A JPEG, PNG or WebP image of at most 5 MiB is required.");
    }
}
