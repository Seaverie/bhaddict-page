package kh.bhaddict.auth

import jakarta.validation.constraints.Email
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Pattern
import jakarta.validation.constraints.Size
import kh.bhaddict.cart.MergeIssue
import java.util.UUID

data class Credentials(
    @field:NotBlank @field:Email @field:Size(max = 254) val email: String,
    @field:Size(min = 12, max = 72) val password: String
)

data class AccountResponse(val id: UUID, val email: String, val role: Role)
data class LoginRequest(
    @field:NotBlank @field:Email @field:Size(max = 254) val email: String,
    @field:Size(min = 12, max = 72) val password: String,
    @field:Pattern(regexp = "[A-Za-z0-9_-]{43}") val guestCartToken: String? = null
)
data class SessionResponse(val accessToken: String, val refreshToken: String, val expiresIn: Long, val cartMergeIssues: List<MergeIssue> = emptyList())
data class RefreshRequest(@field:Pattern(regexp = "[A-Za-z0-9_-]{43}") val refreshToken: String)

data class PhoneRequest(
    @field:Pattern(regexp = kh.bhaddict.common.CAMBODIAN_PHONE_PATTERN) val phone: String,
    @field:Pattern(regexp = "[A-Za-z0-9_-]{43}") val guestSession: String? = null
)

data class ChallengeResponse(val challengeId: UUID)
data class PhoneVerifyRequest(
    val challengeId: UUID,
    @field:Pattern(regexp = "[0-9]{6}") val code: String,
    @field:Pattern(regexp = "[A-Za-z0-9_-]{43}") val guestSession: String? = null
)
data class PhoneVerifiedResponse(
    val phone: String, val checkoutProof: String?,
    @get:com.fasterxml.jackson.annotation.JsonIgnore val guestCredential: String? = null
)

data class PasswordResetRequest(@field:NotBlank @field:Email @field:Size(max = 254) val email: String)
data class PasswordResetConfirm(
    val challengeId: UUID,
    @field:Pattern(regexp = "[0-9]{6}") val code: String,
    @field:Pattern(regexp = "[A-Za-z0-9_-]{43}") val token: String,
    @field:Size(min = 12, max = 72) val password: String
)
