package com.healthcare.security;

import org.springframework.test.context.ActiveProfiles;

import com.healthcare.common.exception.UnauthorizedException;
import com.healthcare.patient.repository.PatientRepository;
import com.healthcare.security.firebase.FirebaseTokenVerifier;
import com.healthcare.security.firebase.VerifiedIdentity;
import com.healthcare.user.entity.Role;
import com.healthcare.user.entity.User;
import com.healthcare.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Authentication and authorization behaviour through the real filter chain (H2 database,
 * Firebase verification mocked at the verifier boundary).
 */
@ActiveProfiles("test")
@SpringBootTest(properties = {
        "app.security.bootstrap-admin-uids=bootstrap-admin-uid",
        "app.cors.allowed-origins=http://localhost:5173"
})
@AutoConfigureMockMvc
class SecurityIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PatientRepository patientRepository;

    @MockBean
    private FirebaseTokenVerifier verifier;

    @BeforeEach
    void setUp() {
        doThrow(new UnauthorizedException("INVALID_TOKEN", "invalid")).when(verifier).verify(anyString());
    }

    private void token(String token, String uid, String email) {
        doReturn(new VerifiedIdentity(uid, email, true, "Test " + uid)).when(verifier).verify(eq(token));
    }

    @Test
    void missingTokenIsRejectedWith401Envelope() throws Exception {
        mockMvc.perform(get("/api/v1/users/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("AUTHENTICATION_REQUIRED"))
                .andExpect(jsonPath("$.timestamp").exists());
    }

    @Test
    void malformedAuthorizationHeaderIsRejected() throws Exception {
        mockMvc.perform(get("/api/v1/users/me").header("Authorization", "Token abc"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("INVALID_TOKEN"));
    }

    @Test
    void invalidExpiredOrRevokedTokenFailsClosed() throws Exception {
        mockMvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer revoked-token"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("INVALID_TOKEN"));
    }

    @Test
    void firstValidRequestCreatesOnePatientAccountWithProfile() throws Exception {
        token("t-new", "uid-new", "New.User@Example.com");

        mockMvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer t-new"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.role").value("PATIENT"))
                .andExpect(jsonPath("$.data.email").value("new.user@example.com"));
        mockMvc.perform(get("/api/v1/patients/me").header("Authorization", "Bearer t-new"))
                .andExpect(status().isOk());

        User user = userRepository.findByFirebaseUid("uid-new").orElseThrow();
        assertEquals(Role.PATIENT, user.getRole());
        assertTrue(patientRepository.findByUserId(user.getId()).isPresent());
        assertEquals(1, userRepository.findAll().stream().filter(u -> u.getFirebaseUid().equals("uid-new")).count());
    }

    @Test
    void secondIdentityWithSameEmailIsNotLinked() throws Exception {
        token("t-a", "uid-a", "shared@example.com");
        token("t-b", "uid-b", "shared@example.com");
        mockMvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer t-a")).andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer t-b"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("ACCOUNT_LINK_REQUIRED"));
        assertTrue(userRepository.findByFirebaseUid("uid-b").isEmpty());
    }

    @Test
    void disabledAccountIsForbidden() throws Exception {
        token("t-off", "uid-off", "off@example.com");
        mockMvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer t-off")).andExpect(status().isOk());
        User user = userRepository.findByFirebaseUid("uid-off").orElseThrow();
        user.setActive(false);
        userRepository.save(user);

        mockMvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer t-off"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("ACCOUNT_DISABLED"));
    }

    @Test
    void patientCannotReachAdminRoutes() throws Exception {
        token("t-p", "uid-p", "p@example.com");
        mockMvc.perform(get("/api/v1/admin/hospitals/pending").header("Authorization", "Bearer t-p"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("ACCESS_DENIED"));
    }

    @Test
    void usersCannotAssignThemselvesARoleThroughProfileUpdate() throws Exception {
        token("t-r", "uid-r", "r@example.com");
        mockMvc.perform(patch("/api/v1/users/me").header("Authorization", "Bearer t-r")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"Renamed\",\"role\":\"ADMIN\",\"email\":\"x@evil.test\",\"firebaseUid\":\"other\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.role").value("PATIENT"))
                .andExpect(jsonPath("$.data.fullName").value("Renamed"))
                .andExpect(jsonPath("$.data.email").value("r@example.com"));
    }

    @Test
    void validationErrorsCarryFieldDetails() throws Exception {
        token("t-v", "uid-v", "v@example.com");
        mockMvc.perform(patch("/api/v1/users/me").header("Authorization", "Bearer t-v")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phoneNumber\":\"not a phone!\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.error.details.phoneNumber").exists());
    }

    @Test
    void operatorConfiguredUidBootstrapsAsAdmin() throws Exception {
        token("t-admin", "bootstrap-admin-uid", "admin@example.com");
        mockMvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer t-admin"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.role").value("ADMIN"));
    }

    @Test
    void corsAllowsOnlyConfiguredOriginsWithoutCredentials() throws Exception {
        mockMvc.perform(options("/api/v1/users/me")
                        .header("Origin", "http://localhost:5173")
                        .header("Access-Control-Request-Method", "GET")
                        .header("Access-Control-Request-Headers", "authorization"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"))
                .andExpect(header().doesNotExist("Access-Control-Allow-Credentials"));

        mockMvc.perform(options("/api/v1/users/me")
                        .header("Origin", "https://evil.example")
                        .header("Access-Control-Request-Method", "GET"))
                .andExpect(status().isForbidden());
    }

    @Test
    void healthEndpointIsPublic() throws Exception {
        mockMvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }
}
