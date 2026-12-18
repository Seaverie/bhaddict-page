package kh.bhaddict.auth

import org.springframework.security.oauth2.jose.jws.MacAlgorithm
import org.springframework.security.oauth2.jwt.*
import org.springframework.stereotype.Component
import java.nio.charset.StandardCharsets.UTF_8
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Clock
import java.time.Duration
import java.util.Base64
import java.util.HexFormat
import java.util.UUID
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

@Component
class AuthTokens(
    secret: AuthSecret,
    private val clock: Clock
) {
    private val random = SecureRandom()
    private val master = secret.load()
    val signingKey = SecretKeySpec(mac(master, "bhaddict/access-token/v1"), "HmacSHA256")
    private val challengeKey = mac(master, "bhaddict/auth-challenge/v1")
    private val orderKey = mac(master, "bhaddict/guest-order/v1")
    private val phoneTrustKey = mac(master, "bhaddict/guest-phone-trust/v1")
    private val encoder = NimbusJwtEncoder.withSecretKey(signingKey).algorithm(MacAlgorithm.HS256).build()
    val accessLifetime: Duration = Duration.ofMinutes(10)

    fun access(account: Account): String {
        val now = clock.instant()
        val claims = JwtClaimsSet.builder()
            .issuer(ISSUER).audience(listOf(AUDIENCE)).subject(account.id.toString())
            .issuedAt(now).expiresAt(now.plus(accessLifetime)).id(UUID.randomUUID().toString())
            .claim("ver", account.tokenVersion).build()
        val header = JwsHeader.with(MacAlgorithm.HS256).type("at+jwt").build()
        return encoder.encode(JwtEncoderParameters.from(header, claims)).tokenValue
    }

    fun opaque(): String = Base64.getUrlEncoder().withoutPadding()
        .encodeToString(ByteArray(32).also(random::nextBytes))

    fun code(): String = random.nextInt(1_000_000).toString().padStart(6, '0')

    fun guestPhoneCredential(): String = opaque().let { id -> "$id.${phoneSignature(id)}" }

    fun isSignedGuestPhoneCredential(value: String): Boolean {
        if (!Regex("[A-Za-z0-9_-]{43}\\.[A-Za-z0-9_-]{43}").matches(value)) return false
        val id = value.substringBefore('.')
        return MessageDigest.isEqual(phoneSignature(id).toByteArray(UTF_8), value.substringAfter('.').toByteArray(UTF_8))
    }

    private fun phoneSignature(id: String) = Base64.getUrlEncoder().withoutPadding().encodeToString(mac(phoneTrustKey, id))

    fun orderAccess(id: UUID, guestCartToken: String): String = Base64.getUrlEncoder().withoutPadding()
        .encodeToString(mac(orderKey, "$id:$guestCartToken"))

    fun rotateOrderAccess(id: UUID, previousToken: String): String = Base64.getUrlEncoder().withoutPadding()
        .encodeToString(mac(orderKey, "rotate:$id:$previousToken"))

    fun hash(raw: String): String = HexFormat.of().formatHex(
        MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(UTF_8))
    )

    fun challengeHash(id: UUID, value: String): String = HexFormat.of().formatHex(mac(challengeKey, "$id:$value"))

    fun matches(challenge: AuthChallenge, value: String): Boolean = MessageDigest.isEqual(
        challenge.secretHash.toByteArray(UTF_8),
        challengeHash(challenge.id, value).toByteArray(UTF_8)
    )

    private fun mac(key: ByteArray, message: String): ByteArray = Mac.getInstance("HmacSHA256").run {
        init(SecretKeySpec(key, "HmacSHA256"))
        doFinal(message.toByteArray(UTF_8))
    }

    companion object {
        const val ISSUER = "bhaddict"
        const val AUDIENCE = "bhaddict-api"
    }
}
