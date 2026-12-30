package hris.ess.common.exception;

public class ConflictException extends EssException {
    public ConflictException(String code, String message) {
        super(code, message);
    }

    public ConflictException(String message) {
        super("CONFLICT", message);
    }
}
