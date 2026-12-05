package com.healthcare.common.exception;

import org.springframework.http.HttpStatus;

import java.util.Map;

public class UnprocessableException extends ApiException {

    public UnprocessableException(String message) {
        super(HttpStatus.UNPROCESSABLE_ENTITY, "UNPROCESSABLE", message);
    }

    public UnprocessableException(String code, String message) {
        super(HttpStatus.UNPROCESSABLE_ENTITY, code, message);
    }

    public UnprocessableException(String code, String message, Map<String, String> details) {
        super(HttpStatus.UNPROCESSABLE_ENTITY, code, message, details);
    }
}
