package kh.bhaddict

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.springframework.jdbc.core.JdbcTemplate
import org.testcontainers.postgresql.PostgreSQLContainer

@Tag("docker")
class DockerPostgresTest {
    @Test
    fun `application applies Flyway migrations to container PostgreSQL`() {
        PostgreSQLContainer("postgres:17").use { database ->
            database.start()
            authTestApp(database.jdbcUrl, database.username, database.password).use { app ->
                val table = app.getBean(JdbcTemplate::class.java).queryForObject(
                    "select to_regclass('public.account') is not null", Boolean::class.java
                )
                assertTrue(table == true)
            }
        }
    }
}
