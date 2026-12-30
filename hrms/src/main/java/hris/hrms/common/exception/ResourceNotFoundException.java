package hris.hrms.common.exception;

public class ResourceNotFoundException extends HrisException {
    public ResourceNotFoundException(String message) {
        super("NOT_FOUND", message);
    }
}
