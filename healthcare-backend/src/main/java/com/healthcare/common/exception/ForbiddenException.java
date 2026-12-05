package com.healthcare.common.exception;

import org.springframework.http.HttpStatus;

import java.util.Map;

public class ForbiddenException extends ApiException {

    public ForbiddenException(String message) {
        super(HttpStatus.FORBIDDEN, "FORBIDDEN", message);
    }

    public ForbiddenException(String code, String message) {
        super(HttpStatus.FORBIDDEN, code, message);
    }

    public ForbiddenException(String code, String message, Map<String, String> details) {
        super(HttpStatus.FORBIDDEN, code, message, details);
    }
}
