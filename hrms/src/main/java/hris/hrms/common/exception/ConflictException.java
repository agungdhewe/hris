package hris.hrms.common.exception;

public class ConflictException extends HrisException {
    public ConflictException(String code, String message) {
        super(code, message);
    }

    public ConflictException(String message) {
        super("CONFLICT", message);
    }
}
