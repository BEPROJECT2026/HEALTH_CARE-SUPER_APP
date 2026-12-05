package com.healthcare.user;

import com.healthcare.common.exception.ConflictException;
import com.healthcare.common.exception.ForbiddenException;
import com.healthcare.config.AppProperties;
import com.healthcare.security.firebase.VerifiedIdentity;
import com.healthcare.user.entity.Role;
import com.healthcare.user.entity.User;
import com.healthcare.user.repository.UserRepository;
import com.healthcare.user.service.IdentityService;
import com.healthcare.user.service.UserService;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class IdentityServiceTest {

    private final UserRepository users = mock(UserRepository.class);
    private final UserService userService = mock(UserService.class);
    private final AppProperties props = new AppProperties();
    private final IdentityService identity = new IdentityService(users, userService, props);

    @Test
    void existingActiveUserIsResolvedWithDatabaseRole() {
        User u = User.builder().id(1L).firebaseUid("u1").email("a@b.c").fullName("A").role(Role.DOCTOR).active(true).build();
        when(users.findByFirebaseUid("u1")).thenReturn(Optional.of(u));
        assertSame(u, identity.resolve(new VerifiedIdentity("u1", "a@b.c", true, "A")));
    }

    @Test
    void disabledUserIsForbidden() {
        User u = User.builder().id(1L).firebaseUid("u1").email("a@b.c").fullName("A").role(Role.PATIENT).active(false).build();
        when(users.findByFirebaseUid("u1")).thenReturn(Optional.of(u));
        assertEquals("ACCOUNT_DISABLED", assertThrows(ForbiddenException.class,
                () -> identity.resolve(new VerifiedIdentity("u1", "a@b.c", true, "A"))).getCode());
    }

    @Test
    void newIdentityWithoutEmailIsRefused() {
        when(users.findByFirebaseUid("u2")).thenReturn(Optional.empty());
        assertThrows(ForbiddenException.class, () -> identity.resolve(new VerifiedIdentity("u2", null, false, null)));
        verify(userService, never()).createAccount(any(), anyBoolean());
    }

    @Test
    void emailCollisionIsNotSilentlyLinked() {
        when(users.findByFirebaseUid("u3")).thenReturn(Optional.empty());
        when(userService.createAccount(any(), anyBoolean()))
                .thenThrow(new ConflictException("ACCOUNT_LINK_REQUIRED", "exists"));
        assertThrows(ConflictException.class, () -> identity.resolve(new VerifiedIdentity("u3", "taken@x.y", true, "T")));
    }

    @Test
    void onlyConfiguredUidsBootstrapAsAdmin() {
        props.getSecurity().getBootstrapAdminUids().add("root-uid");
        when(users.findByFirebaseUid(anyString())).thenReturn(Optional.empty());
        User created = User.builder().id(9L).role(Role.ADMIN).active(true).build();
        when(userService.createAccount(any(), eq(true))).thenReturn(created);
        when(userService.createAccount(any(), eq(false))).thenReturn(User.builder().id(10L).role(Role.PATIENT).active(true).build());
        assertEquals(Role.ADMIN, identity.resolve(new VerifiedIdentity("root-uid", "r@x.y", true, "R")).getRole());
        assertEquals(Role.PATIENT, identity.resolve(new VerifiedIdentity("other", "o@x.y", true, "O")).getRole());
    }
}
