package com.healthcare.security.principal;

import com.healthcare.common.exception.ForbiddenException;
import com.healthcare.user.entity.Role;

import java.util.Arrays;

/**
 * The verified caller of a request: database user ID and role plus client IP for audit.
 * Services receive an Actor instead of trusting identifiers from request bodies.
 */
public record Actor(Long userId, Role role, String ipAddress) {

    public boolean is(Role... roles) {
        return Arrays.asList(roles).contains(role);
    }

    public void require(Role... roles) {
        if (!is(roles)) {
            throw new ForbiddenException("ROLE_NOT_PERMITTED", "Your account role cannot perform this action");
        }
    }

    public static Actor system() {
        return new Actor(null, null, null);
    }
}
