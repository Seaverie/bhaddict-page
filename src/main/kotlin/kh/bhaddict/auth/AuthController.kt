package kh.bhaddict.auth

import jakarta.servlet.http.HttpServletRequest
import jakarta.validation.Valid
import kh.bhaddict.common.ApiFailure
import kh.bhaddict.common.EphemeralStore
import org.springframework.http.HttpStatus
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.*
import java.time.Duration
import java.util.Locale
import java.util.UUID

@RestController
@RequestMapping("/api/v1/auth")
class AuthController(
    private val service: AuthService,
    private val store: EphemeralStore,
    private val protection: kh.bhaddict.common.DataProtection, private val phoneTrust: PhoneTrust
) {
    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    fun register(@Valid @RequestBody input: Credentials, request: HttpServletRequest): AccountResponse {
        limit("register-ip", request.remoteAddr, 10)
        return service.register(input)
    }

    @PostMapping("/login")
    fun login(@Valid @RequestBody input: LoginRequest, request: HttpServletRequest): SessionResponse {
        limit("login-ip", request.remoteAddr, 30)
        limit("login-email", input.email.trim().lowercase(Locale.ROOT), 10)
        return service.login(input)
    }

    @PostMapping("/refresh")
    fun refresh(@Valid @RequestBody input: RefreshRequest, request: HttpServletRequest): SessionResponse {
        limit("refresh-ip", request.remoteAddr, 120)
        return service.refresh(input.refreshToken)
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun logout(@Valid @RequestBody input: RefreshRequest, request: HttpServletRequest) {
        limit("logout-ip", request.remoteAddr, 120)
        service.logout(input.refreshToken)
    }

    @PostMapping("/otp/request")
    @ResponseStatus(HttpStatus.ACCEPTED)
    fun requestPhone(
        @Valid @RequestBody input: PhoneRequest, @AuthenticationPrincipal jwt: Jwt?, request: HttpServletRequest
    ): ChallengeResponse {
        val normalized = input.copy(phone = kh.bhaddict.common.canonicalCambodianPhone(input.phone))
        limitSms(request.remoteAddr, normalized.phone)
        return service.requestPhone(normalized, jwt?.subject?.let(UUID::fromString))
    }

    @PostMapping("/otp/verify")
    fun verifyPhone(
        @Valid @RequestBody input: PhoneVerifyRequest, @AuthenticationPrincipal jwt: Jwt?, request: HttpServletRequest,
        response: jakarta.servlet.http.HttpServletResponse
    ): PhoneVerifiedResponse {
        limit("phone-verify-ip", request.remoteAddr, 30)
        return service.verifyPhone(input, jwt?.subject?.let(UUID::fromString)).also {
            it.guestCredential?.let { raw -> response.addHeader("Set-Cookie", phoneTrust.cookie(raw, request.isSecure).toString()) }
        }
    }

    @PostMapping("/password-reset/request")
    @ResponseStatus(HttpStatus.ACCEPTED)
    fun requestReset(@Valid @RequestBody input: PasswordResetRequest, request: HttpServletRequest): ChallengeResponse {
        limit("reset-ip", request.remoteAddr, 10)
        limit("reset-email", input.email.trim().lowercase(Locale.ROOT), 3, Duration.ofMinutes(10))
        return service.requestReset(input.email) { phone ->
            try {
                limitSms(request.remoteAddr, phone)
                true
            } catch (_: ApiFailure) {
                false
            }
        }
    }

    @PostMapping("/password-reset/confirm")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun reset(@Valid @RequestBody input: PasswordResetConfirm, request: HttpServletRequest) {
        limit("reset-confirm-ip", request.remoteAddr, 10)
        service.reset(input)
    }

    private fun limit(action: String, subject: String, max: Int, window: Duration = Duration.ofMinutes(1)) {
        if (!store.permit("auth:$action:${protection.lookup("rate-limit", subject)}", max, window)) {
            throw ApiFailure(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED", "Too many attempts. Try again later.")
        }
    }

    private fun limitSms(ip: String, phone: String) {
        limit("phone-ip", ip, 10)
        limit("phone-number", phone, 3, Duration.ofMinutes(10))
        limit("sms-daily-ip", ip, 30, Duration.ofDays(1))
        limit("sms-daily-number", phone, 8, Duration.ofDays(1))
    }
}
