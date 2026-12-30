package hris.hrms.auth.controller;

import hris.hrms.auth.dto.AuthDtos.ResetPasswordRequest;
import hris.hrms.common.exception.GlobalExceptionHandler;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.web.bind.MethodArgumentNotValidException;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class ResetPasswordValidationTest {

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    @Test
    void mismatchedConfirmPasswordShouldProduceConfirmPasswordFieldError() throws Exception {
        ResetPasswordRequest req = new ResetPasswordRequest("tok-1", "StrongPass@123", "Different@123");
        Set<ConstraintViolation<ResetPasswordRequest>> violations = validator.validate(req);
        assertFalse(violations.isEmpty());
        assertTrue(violations.stream().anyMatch(v -> "confirmPassword".equals(v.getPropertyPath().toString())));

        BeanPropertyBindingResult binding = new BeanPropertyBindingResult(req, "resetPasswordRequest");
        for (ConstraintViolation<ResetPasswordRequest> v : violations) {
            binding.rejectValue(v.getPropertyPath().toString(), "AssertTrue", v.getMessage());
        }
        var resp = new GlobalExceptionHandler().handleValidation(
                new MethodArgumentNotValidException(
                        new org.springframework.core.MethodParameter(
                                ResetPasswordValidationTest.class.getDeclaredMethod("dummy", ResetPasswordRequest.class), 0),
                        binding));
        assertEquals(400, resp.getStatusCode().value());
        assertEquals("VALIDATION_ERROR", resp.getBody().code());
        assertTrue(resp.getBody().field_errors().stream().anyMatch(fe -> "confirmPassword".equals(fe.field())));
    }

    @SuppressWarnings("unused")
    void dummy(ResetPasswordRequest req) {
    }
}
