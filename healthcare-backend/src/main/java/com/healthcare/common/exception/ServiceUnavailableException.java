package com.healthcare.common.exception;

import org.springframework.http.HttpStatus;

import java.util.Map;

public class ServiceUnavailableException extends ApiException {

    public ServiceUnavailableException(String message) {
        super(HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_UNAVAILABLE", message);
    }

    public ServiceUnavailableException(String code, String message) {
        super(HttpStatus.SERVICE_UNAVAILABLE, code, message);
    }

    public ServiceUnavailableException(String code, String message, Map<String, String> details) {
        super(HttpStatus.SERVICE_UNAVAILABLE, code, message, details);
    }
}
