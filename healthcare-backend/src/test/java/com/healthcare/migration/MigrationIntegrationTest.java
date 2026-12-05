package com.healthcare.migration;

import com.healthcare.support.PostgresIntegrationTest;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Fresh databases are migrated by the application context (with Hibernate validation).
 * The upgrade test migrates a separate database to the starter's V8, inserts legacy data,
 * then applies the remaining migrations.
 */
class MigrationIntegrationTest extends PostgresIntegrationTest {

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void freshDatabaseIsFullyMigratedAndValidated() {
        Integer latest = jdbc.queryForObject(
                "select max(cast(version as int)) from flyway_schema_history where success", Integer.class);
        assertNotNull(latest);
        assertTrue(latest >= 15);
    }

    @Test
    void starterSchemaUpgradesWithoutLosingData() throws Exception {
        jdbc.execute("CREATE DATABASE legacy_upgrade");
        String url = POSTGRES.getJdbcUrl().replaceFirst("/[^/?]+(\\?|$)", "/legacy_upgrade$1");
        Flyway.configure().dataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword())
                .locations("classpath:db/migration").target("8").load().migrate();
        try (Connection c = DriverManager.getConnection(url, POSTGRES.getUsername(), POSTGRES.getPassword());
             Statement s = c.createStatement()) {
            s.execute("insert into users(firebase_uid,email,full_name,role,created_at,updated_at) values"
                    + "('legacy-p','p@legacy.test','P','PATIENT',now(),now()),('legacy-d','d@legacy.test','D','DOCTOR',now(),now())");
            s.execute("insert into patients(user_id,created_at,updated_at) values(1,now(),now())");
            s.execute("insert into hospitals(name,address,city,state,verified,created_at,updated_at) values('H','a','c','s',true,now(),now())");
            s.execute("insert into user_hospitals values(2,1)");
            s.execute("insert into consents(patient_id,hospital_id,scope,status,created_at,updated_at) values(1,1,'BASIC_PROFILE','GRANTED',now(),now())");
            s.execute("insert into insurance_providers(name,code,created_at,updated_at) values('Ins','I1',now(),now())");
            s.execute("insert into insurance_policies(patient_id,provider_id,policy_number,member_id,status,created_at,updated_at) "
                    + "values(1,1,'POL123456','MEM98765','ACTIVE',now(),now())");
        }
        Flyway.configure().dataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword())
                .locations("classpath:db/migration").load().migrate();
        try (Connection c = DriverManager.getConnection(url, POSTGRES.getUsername(), POSTGRES.getPassword());
             Statement s = c.createStatement()) {
            ResultSet scopes = s.executeQuery("select scope from consent_scopes where consent_id = 1");
            assertTrue(scopes.next());
            assertEquals("BASIC_PROFILE", scopes.getString(1));
            ResultSet policy = s.executeQuery("select policy_number_last4, identifiers_encrypted from insurance_policies where id = 1");
            assertTrue(policy.next());
            assertEquals("3456", policy.getString(1));
            assertFalse(policy.getBoolean(2));
            ResultSet membership = s.executeQuery("select active from user_hospitals where user_id = 2");
            assertTrue(membership.next());
            assertTrue(membership.getBoolean(1));
        }
    }
}
