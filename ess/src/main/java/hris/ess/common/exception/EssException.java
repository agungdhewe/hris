package hris.ess.common.exception;

import java.util.Objects;

public abstract class EssException extends RuntimeException {

    private final String code;

    protected EssException(String code, String message) {
        super(Objects.requireNonNull(message, "message must not be null"));
        this.code = Objects.requireNonNull(code, "code must not be null");
    }

    public String getCode() {
        return code;
    }
}
