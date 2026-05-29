package com.internhiring.backend.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;

@Component
@RequiredArgsConstructor
@Slf4j
public class RoleSchemaInitializer implements ApplicationRunner {

    private final JdbcTemplate jdbcTemplate;
    private final DataSource dataSource;

    @Override
    public void run(ApplicationArguments args) throws Exception {
        try (Connection connection = dataSource.getConnection()) {
            if (!connection.getMetaData().getURL().startsWith("jdbc:postgresql:")) {
                log.info("Skipping PostgreSQL role schema initializer for non-PostgreSQL datasource");
                return;
            }
        }

        jdbcTemplate.execute("""
                DO $$
                DECLARE
                    role_check_name text;
                BEGIN
                    SELECT con.conname
                    INTO role_check_name
                    FROM pg_constraint con
                    JOIN pg_class rel ON rel.oid = con.conrelid
                    JOIN pg_namespace nsp ON nsp.oid = rel.relnamespace
                    WHERE nsp.nspname = current_schema()
                      AND rel.relname = 'users'
                      AND con.contype = 'c'
                      AND pg_get_constraintdef(con.oid) ILIKE '%role%'
                    LIMIT 1;

                    IF role_check_name IS NOT NULL THEN
                        EXECUTE format('ALTER TABLE users DROP CONSTRAINT %I', role_check_name);
                    END IF;

                    ALTER TABLE users
                        ADD CONSTRAINT users_role_check
                        CHECK (role IN ('ADMIN', 'CANDIDATE', 'RECRUITER', 'MODERATOR'));
                END $$;
                """);
        log.info("Ensured users.role supports MODERATOR");
    }
}
