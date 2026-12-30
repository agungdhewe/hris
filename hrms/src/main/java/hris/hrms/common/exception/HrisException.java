package hris.hrms.common.exception;

import java.util.Objects;

/**
 * Exception dasar domain/aplikasi dengan kode error terstruktur.
 */
public abstract class HrisException extends RuntimeException {

    private final String code;

    protected HrisException(String code, String message) {
        super(Objects.requireNonNull(message, "message must not be null"));
        this.code = Objects.requireNonNull(code, "code must not be null");
    }

    public String getCode() {
        return code;
    }
}
