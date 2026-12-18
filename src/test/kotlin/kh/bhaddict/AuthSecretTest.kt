package kh.bhaddict

import kh.bhaddict.auth.AuthSecret
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.springframework.mock.env.MockEnvironment
import java.nio.file.Files
import java.nio.file.Path
import java.util.Base64

class AuthSecretTest {
    @TempDir lateinit var directory: Path

    @Test
    fun `default dev generates and reuses a local secret`() {
        val environment = environment().apply { setDefaultProfiles("dev") }
        val first = AuthSecret(environment).load()
        assertEquals(32, first.size)
        assertArrayEquals(first, AuthSecret(environment).load())
    }

    @Test
    fun `production requires configuration even when dev is also active`() {
        val environment = environment().apply { setActiveProfiles("dev", "prod") }
        assertThrows(IllegalStateException::class.java) { AuthSecret(environment).load() }
        assertFalse(Files.exists(directory.resolve("auth.key")))
    }

    @Test
    fun `configured secret takes precedence over the local file`() {
        val expected = ByteArray(32) { 1 }
        val environment = environment().apply {
            setActiveProfiles("dev")
            setProperty("bhaddict.auth.secret", Base64.getEncoder().encodeToString(expected))
        }
        assertArrayEquals(expected, AuthSecret(environment).load())
        assertFalse(Files.exists(directory.resolve("auth.key")))
    }

    private fun environment() = MockEnvironment()
        .withProperty("bhaddict.auth.dev-secret-path", directory.resolve("auth.key").toString())
}
