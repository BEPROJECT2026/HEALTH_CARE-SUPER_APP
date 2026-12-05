package com.healthcare.security.firebase;

import com.healthcare.common.exception.ApiException;
import com.healthcare.security.principal.AuthenticatedUser;
import com.healthcare.user.entity.User;
import com.healthcare.user.service.IdentityService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Authenticates {@code Authorization: Bearer <Firebase ID token>}.
 *
 * <p>Fail closed: a present but malformed, invalid, expired or revoked token ends the
 * request with 401; a disabled account ends it with 403. No exception is swallowed into
 * an authenticated state. Requests without the header continue anonymously and are
 * rejected by the authorization rules for protected routes.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class FirebaseAuthenticationFilter extends OncePerRequestFilter {

    private final FirebaseTokenVerifier tokenVerifier;
    private final IdentityService identityService;
    private final JsonErrorWriter errorWriter;

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header == null || header.isBlank()) {
            filterChain.doFilter(request, response);
            return;
        }
        if (!header.regionMatches(true, 0, "Bearer ", 0, 7) || header.length() <= 7) {
            errorWriter.write(response, HttpServletResponse.SC_UNAUTHORIZED, "INVALID_TOKEN",
                    "Use a Bearer token in the Authorization header");
            return;
        }
        User user;
        try {
            VerifiedIdentity identity = tokenVerifier.verify(header.substring(7).trim());
            user = identityService.resolve(identity);
        } catch (ApiException e) {
            errorWriter.write(response, e.getStatus().value(), e.getCode(), e.getMessage());
            return;
        } catch (RuntimeException e) {
            log.error("Authentication could not be completed ({})", e.getClass().getSimpleName());
            errorWriter.write(response, HttpServletResponse.SC_UNAUTHORIZED, "AUTHENTICATION_FAILED",
                    "Authentication could not be completed. Sign in again");
            return;
        }

        AuthenticatedUser principal = new AuthenticatedUser(user);
        UsernamePasswordAuthenticationToken authentication =
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities());
        authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        try {
            filterChain.doFilter(request, response);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
