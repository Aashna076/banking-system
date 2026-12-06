package com.banking.transaction;

import com.banking.transaction.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.mock;

class GlobalExceptionHandlerTest {

    @Test
    void badCredentialsReturnUnauthorizedWithUsefulMessage() {
        var response = new GlobalExceptionHandler()
                .handleBadCredentials(
                        new BadCredentialsException("Bad credentials"));

        assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode());
        assertEquals("Invalid email or password.",
                response.getBody().get("message"));
    }

    @Test
    void dataIntegrityConflictsReturnSafeConflictMessage() {
        var response = new GlobalExceptionHandler()
                .handleDataConflict(
                        new DataIntegrityViolationException("database detail"));

        assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
        assertEquals("The request conflicts with an existing record.",
                response.getBody().get("message"));
    }

    @Test
    void disabledAccountReturnsUnauthorizedWithoutLeakingInternalDetails() {
        var response = new GlobalExceptionHandler()
                .handleAuthentication(
                        new DisabledException("User is disabled"));

        assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode());
        assertEquals("Authentication failed.", response.getBody().get("message"));
    }

    @Test
    void accessDeniedReturnsForbidden() {
        var response = new GlobalExceptionHandler()
                .handleAccessDenied(new AccessDeniedException("Denied"));

        assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode());
        assertEquals("Access denied.", response.getBody().get("message"));
    }

    @Test
    void malformedJsonReturnsBadRequest() {
        var response = new GlobalExceptionHandler()
                .handleMalformedRequest(new HttpMessageNotReadableException(
                        "Cannot deserialize enum", mock(HttpInputMessage.class)));

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertEquals("Invalid request format or parameters",
                response.getBody().get("message"));
    }

    @Test
    void unexpectedExceptionMasksInternalDetails() {
        var response = new GlobalExceptionHandler()
                .handleUnexpected(new RuntimeException("jdbc:mysql://secret-host"));

        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.getStatusCode());
        assertFalse(response.getBody().get("message").contains("jdbc"));
    }
}
