package com.healthcare.common.web;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Uses the servlet remote address. Forwarded headers are honoured only when
 * {@code server.forward-headers-strategy} is configured for a trusted proxy.
 */
public final class ClientIp {

    private ClientIp() {
    }

    public static String of(HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        String ip = request.getRemoteAddr();
        return ip == null || ip.length() > 50 ? null : ip;
    }
}
