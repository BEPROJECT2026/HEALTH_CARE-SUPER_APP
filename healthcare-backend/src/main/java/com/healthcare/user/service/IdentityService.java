package com.healthcare.user.service;

import com.healthcare.common.exception.ConflictException;
import com.healthcare.common.exception.ForbiddenException;
import com.healthcare.common.exception.UnauthorizedException;
import com.healthcare.config.AppProperties;
import com.healthcare.security.firebase.VerifiedIdentity;
import com.healthcare.user.entity.User;
import com.healthcare.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * Maps a verified Firebase identity onto the local account, creating a PATIENT account
 * (with its patient profile, in one transaction) on the first authenticated request.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class IdentityService {

    private final UserRepository userRepository;
    private final UserService userService;
    private final AppProperties properties;

    public User resolve(VerifiedIdentity identity) {
        if (identity == null || !StringUtils.hasText(identity.uid())) {
            throw new UnauthorizedException("INVALID_TOKEN", "Sign in again to continue");
        }
        User user = userRepository.findByFirebaseUid(identity.uid()).orElse(null);
        if (user == null) {
            user = bootstrap(identity);
        } else {
            userService.ensurePatientProfile(user);
        }
        if (!user.isActive()) {
            throw new ForbiddenException("ACCOUNT_DISABLED", "This account has been disabled");
        }
        return user;
    }

    private User bootstrap(VerifiedIdentity identity) {
        if (!StringUtils.hasText(identity.email())) {
            throw new ForbiddenException("EMAIL_REQUIRED", "Your sign-in method must provide an email address");
        }
        boolean admin = properties.getSecurity().getBootstrapAdminUids().contains(identity.uid());
        try {
            return userService.createAccount(identity, admin);
        } catch (DataIntegrityViolationException e) {
            // A concurrent first request created the account, or the email belongs to another identity.
            return userRepository.findByFirebaseUid(identity.uid())
                    .orElseThrow(() -> new ConflictException("ACCOUNT_LINK_REQUIRED",
                            "An account with this email already exists. Contact support to link sign-in methods"));
        }
    }
}
