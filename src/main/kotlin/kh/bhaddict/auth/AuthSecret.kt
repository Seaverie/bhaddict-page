package kh.bhaddict.auth

import org.springframework.core.env.Environment
import org.springframework.core.env.Profiles
import org.springframework.stereotype.Component
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.charset.StandardCharsets.US_ASCII
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption.READ
import java.nio.file.StandardOpenOption.WRITE
import java.nio.file.attribute.PosixFilePermissions
import java.security.SecureRandom
import java.util.Base64

@Component
class AuthSecret(private val environment: Environment) {
    fun load(): ByteArray {
        val configured = environment.getProperty("bhaddict.auth.secret").orEmpty()
        if (configured.isNotBlank()) return decode(configured, "AUTH_SECRET")
        check(environment.acceptsProfiles(Profiles.of("dev & !prod & !postgres"))) {
            "Set AUTH_SECRET to at least 32 random bytes encoded as Base64."
        }
        return localSecret(Path.of(environment.getProperty("bhaddict.auth.dev-secret-path", ".bhaddict/dev-auth-secret")))
    }

    private fun localSecret(path: Path): ByteArray {
        val parent = path.toAbsolutePath().parent
        Files.createDirectories(parent)
        try {
            if (Files.getFileStore(parent).supportsFileAttributeView("posix")) {
                Files.createFile(path, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")))
            } else {
                Files.createFile(path)
            }
        } catch (_: FileAlreadyExistsException) {
            // Another startup can create the file before this instance takes the lock.
        }
        FileChannel.open(path, READ, WRITE).use { file ->
            file.lock().use {
                if (file.size() == 0L) {
                    val bytes = ByteArray(32).also(SecureRandom()::nextBytes)
                    val encoded = ByteBuffer.wrap(Base64.getEncoder().encode(bytes))
                    while (encoded.hasRemaining()) file.write(encoded)
                    file.force(true)
                    return bytes
                }
                check(file.size() <= 4096) { "The local auth secret file is too large." }
                val encoded = ByteBuffer.allocate(file.size().toInt())
                while (encoded.hasRemaining() && file.read(encoded) != -1) {
                    // Read the entire stored key under the lock.
                }
                return decode(String(encoded.array(), US_ASCII).trim(), "The local auth secret file")
            }
        }
    }

    private fun decode(encoded: String, label: String): ByteArray {
        val bytes = try {
            Base64.getDecoder().decode(encoded)
        } catch (_: IllegalArgumentException) {
            throw IllegalArgumentException("$label must be valid Base64.")
        }
        require(bytes.size >= 32) { "$label must encode at least 32 bytes." }
        return bytes
    }
}
