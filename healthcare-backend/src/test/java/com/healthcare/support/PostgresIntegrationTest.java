package com.healthcare.support;

import com.healthcare.security.principal.Actor;
import com.healthcare.user.entity.Role;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Base class for tests that need real PostgreSQL behaviour: Flyway migrations, Hibernate
 * schema validation, partial unique indexes, row locks and ON CONFLICT idempotency.
 * Runs against a Testcontainers PostgreSQL 15 instance; skipped (not failed) only when no
 * Docker daemon is available. CI runs these on every push.
 */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
public abstract class PostgresIntegrationTest {

    /** 32 zero bytes, base64. Test-only key. */
    public static final String TEST_DATA_KEY = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=";

    protected static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:15-alpine");

    @DynamicPropertySource
    static void postgresProperties(DynamicPropertyRegistry registry) throws Exception {
        if (!POSTGRES.isRunning()) {
            POSTGRES.start();
        }
        Path storage = Files.createTempDirectory("hc-files");
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
        registry.add("spring.jpa.database-platform", () -> "org.hibernate.dialect.PostgreSQLDialect");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
        registry.add("spring.flyway.enabled", () -> "true");
        registry.add("spring.flyway.locations", () -> "classpath:db/migration");
        registry.add("app.crypto.data-key", () -> TEST_DATA_KEY);
        registry.add("app.storage.local-path", storage::toString);
        registry.add("app.outbox.poll-interval-ms", () -> "3600000");
    }

    protected static Actor actor(Long userId, Role role) {
        return new Actor(userId, role, "127.0.0.1");
    }
}
