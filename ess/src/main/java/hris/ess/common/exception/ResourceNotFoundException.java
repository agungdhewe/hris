package hris.ess.common.exception;

public class ResourceNotFoundException extends EssException {
    public ResourceNotFoundException(String message) {
        super("NOT_FOUND", message);
    }
}
