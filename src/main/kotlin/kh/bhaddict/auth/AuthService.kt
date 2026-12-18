package kh.bhaddict.auth

import kh.bhaddict.common.ApiFailure
import kh.bhaddict.cart.CartService
import org.slf4j.LoggerFactory
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.http.HttpStatus
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.stereotype.Service
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.Locale
import java.util.UUID

@Service
class AuthService(
    private val accounts: AccountRepository,
    private val refreshSessions: RefreshRepository,
    private val challenges: ChallengeRepository,
    private val passwords: PasswordEncoder,
    private val tokens: AuthTokens,
    private val sms: SmsSender,
    private val email: ResetEmailSender,
    private val carts: CartService,
    private val clock: Clock,
    private val phoneTrust: PhoneTrust,
    private val protection: kh.bhaddict.common.DataProtection,
    private val limiter: kh.bhaddict.common.EphemeralStore,
    transactionManager: PlatformTransactionManager
) {
    private val transaction = TransactionTemplate(transactionManager)
    private val dummyPassword = checkNotNull(passwords.encode(tokens.opaque()))
    private val logger = LoggerFactory.getLogger(javaClass)

    fun register(request: Credentials): AccountResponse {
        val passwordHash = checkNotNull(passwords.encode(validPassword(request.password)))
        val normalized = normalize(request.email)
        val account = Account(UUID.randomUUID(), normalized, passwordHash, emailLookup = protection.lookup("email", normalized))
        try {
            accounts.saveAndFlush(account)
        } catch (_: DataIntegrityViolationException) {
            throw ApiFailure(HttpStatus.CONFLICT, "EMAIL_IN_USE", "This email is already registered.")
        }
        return AccountResponse(account.id, account.email, account.role)
    }

    fun login(request: LoginRequest): SessionResponse {
        val lookup = protection.lookup("email", normalize(request.email))
        val candidate = accounts.findByEmailLookup(lookup)
        val locked = "auth:locked:$lookup"
        val failures = "auth:login-failures:$lookup"
        val window = Duration.ofMinutes(15)
        if (limiter.get(locked) != null) throw invalidCredentials()
        val hash = candidate?.passwordHash ?: dummyPassword
        if (!passwords.matches(validPassword(request.password), hash) || candidate == null) {
            if (!limiter.permit(failures, 4, window)) limiter.put(locked, "1", window)
            throw invalidCredentials()
        }
        limiter.resetRate(failures)
        return transaction.execute {
            val account = accounts.lockById(candidate.id) ?: throw invalidCredentials()
            if (account.passwordHash != hash) throw invalidCredentials()
            val issues = request.guestCartToken?.let { carts.mergeAtLogin(account.id, it) }.orEmpty()
            issueSession(account, UUID.randomUUID(), clock.instant().plus(Duration.ofDays(30))).copy(cartMergeIssues = issues)
        }
    }

    fun refresh(raw: String): SessionResponse {
        val hash = tokens.hash(raw)
        val result = transaction.execute {
            val account = refreshSessions.ownerOf(hash)?.let(accounts::lockById) ?: return@execute null
            val session = refreshSessions.lockByHash(hash) ?: return@execute null
            val now = clock.instant()
            if (session.revokedAt != null || !session.expiresAt.isAfter(now)) return@execute null
            if (session.usedAt != null) {
                refreshSessions.revokeFamily(session.familyId, now)
                return@execute null
            }
            session.usedAt = now
            issueSession(account, session.familyId, session.expiresAt)
        }
        return result ?: throw invalidCredentials()
    }

    fun logout(raw: String) {
        val hash = tokens.hash(raw)
        transaction.executeWithoutResult {
            val owner = refreshSessions.ownerOf(hash) ?: return@executeWithoutResult
            accounts.lockById(owner) ?: return@executeWithoutResult
            val session = refreshSessions.lockByHash(hash) ?: return@executeWithoutResult
            refreshSessions.revokeFamily(session.familyId, clock.instant())
        }
    }

    fun requestPhone(request: PhoneRequest, accountId: UUID?): ChallengeResponse {
        val binding = phoneBinding(accountId, request.guestSession)
        val purpose = if (binding == null) ChallengePurpose.PHONE else ChallengePurpose.GUEST_PHONE
        val code = tokens.code()
        val challenge = challenge(purpose, request.phone, accountId, binding, code, Duration.ofMinutes(5))
        challenges.saveAndFlush(challenge)
        sms.send(request.phone, "Your Bhaddict verification code is $code. It expires in 5 minutes.")
        return ChallengeResponse(challenge.id)
    }

    fun verifyPhone(request: PhoneVerifyRequest, accountId: UUID?): PhoneVerifiedResponse {
        val binding = phoneBinding(accountId, request.guestSession)
        val purpose = if (binding == null) ChallengePurpose.PHONE else ChallengePurpose.GUEST_PHONE
        val result = transaction.execute {
            if (accountId != null) phoneTrust.lockVerification()
            val account = accountId?.let { accounts.lockById(it) ?: return@execute null }
            val challenge = challenges.lockById(request.challengeId) ?: return@execute null
            if (challenge.purpose != purpose || challenge.accountId != accountId || challenge.guestBinding != binding) {
                return@execute null
            }
            val now = clock.instant()
            if (challenge.verifiedAt != null || !verifyChallenge(challenge, request.code, now)) return@execute null
            challenge.verifiedAt = now
            val proof = tokens.opaque()
            challenge.proofHash = tokens.hash(proof)
            challenge.expiresAt = now.plus(Duration.ofMinutes(20))
            if (account != null) phoneTrust.verifyAccount(account, challenge.target)
            PhoneVerifiedResponse(challenge.target, proof, if (account == null) phoneTrust.issueGuest(challenge.target) else null)
        }
        return result ?: throw invalidChallenge()
    }

    @Transactional(propagation = Propagation.MANDATORY)
    fun consumeGuestPhoneProof(rawProof: String, guestSession: String, phone: String) {
        consumeCheckoutPhoneProof(rawProof, null, guestSession, phone)
    }

    @Transactional(propagation = Propagation.MANDATORY)
    fun consumeCheckoutPhoneProof(rawProof: String, account: UUID?, guestSession: String?, phone: String) {
        val challenge = challenges.findByProofHash(tokens.hash(rawProof)) ?: throw invalidChallenge()
        val now = clock.instant()
        val purpose = if (account == null) ChallengePurpose.GUEST_PHONE else ChallengePurpose.PHONE
        if (challenge.purpose != purpose || challenge.accountId != account || challenge.target != phone ||
            challenge.verifiedAt == null || challenge.consumedAt != null || !challenge.expiresAt.isAfter(now) ||
            challenge.guestBinding != guestSession?.let(tokens::hash)
        ) throw invalidChallenge()
        challenge.consumedAt = now
    }

    fun requestReset(address: String, permitSms: (String) -> Boolean = { true }): ChallengeResponse {
        val account = accounts.findByEmailLookup(protection.lookup("email", normalize(address))) ?: return ChallengeResponse(UUID.randomUUID())
        val raw = tokens.opaque()
        val code = tokens.code()
        val phone = account.verifiedPhone?.takeIf { account.phoneVerifiedAt != null }
        if (phone != null && !permitSms(phone)) return ChallengeResponse(UUID.randomUUID())
        val challenge = challenge(ChallengePurpose.RESET, account.email, account.id, null,
            "$raw:$code", Duration.ofMinutes(20)).also { it.resetPhoneLookup = account.phoneLookup }
        challenges.saveAndFlush(challenge)
        try {
            if (phone != null) sms.send(phone, "Your Bhaddict password reset code is $code. It expires in 20 minutes.")
            email.send(account.email, challenge.id, raw, code.takeIf { phone == null })
        } catch (exception: Exception) {
            logger.warn("Password reset delivery failed ({})", exception.javaClass.simpleName)
        }
        return ChallengeResponse(challenge.id)
    }

    fun reset(request: PasswordResetConfirm) {
        val password = validPassword(request.password)
        val accountId = challenges.findById(request.challengeId).orElse(null)?.accountId ?: throw invalidChallenge()
        val changed = transaction.execute {
            val account = accounts.lockById(accountId) ?: return@execute false
            val challenge = challenges.lockById(request.challengeId) ?: return@execute false
            val now = clock.instant()
            if (challenge.purpose != ChallengePurpose.RESET || challenge.accountId != account.id ||
                challenge.resetPhoneLookup != account.phoneLookup || !verifyChallenge(challenge, "${request.token}:${request.code}", now)
            ) return@execute false
            account.passwordHash = checkNotNull(passwords.encode(password))
            account.tokenVersion += 1
            challenges.consumeResets(account.id, now)
            refreshSessions.revokeAll(account.id, now)
            true
        }
        if (changed != true) throw invalidChallenge()
    }

    private fun issueSession(account: Account, family: UUID, expiresAt: Instant): SessionResponse {
        val raw = tokens.opaque()
        refreshSessions.save(RefreshSession(tokens.hash(raw), account.id, family, expiresAt))
        return SessionResponse(tokens.access(account), raw, tokens.accessLifetime.seconds)
    }

    private fun verifyChallenge(challenge: AuthChallenge, raw: String, now: Instant): Boolean {
        if (challenge.consumedAt != null || !challenge.expiresAt.isAfter(now) || challenge.attempts >= 5) return false
        if (tokens.matches(challenge, raw)) return true
        challenge.attempts += 1
        return false
    }

    private fun challenge(
        purpose: ChallengePurpose, target: String, account: UUID?, binding: String?, raw: String, ttl: Duration
    ): AuthChallenge {
        val id = UUID.randomUUID()
        return AuthChallenge(id, purpose, target, account, binding, tokens.challengeHash(id, raw), clock.instant().plus(ttl))
    }

    private fun phoneBinding(account: UUID?, guest: String?): String? {
        if ((account == null) == (guest == null)) {
            throw ApiFailure(HttpStatus.BAD_REQUEST, "PHONE_SCOPE_REQUIRED", "Provide either a guest session or an access token.")
        }
        return guest?.let(tokens::hash)
    }

    private fun validPassword(password: String): String {
        if (password.toByteArray(Charsets.UTF_8).size > 72) {
            throw ApiFailure(HttpStatus.BAD_REQUEST, "PASSWORD_TOO_LONG", "The password exceeds 72 UTF-8 bytes.")
        }
        return password
    }

    private fun normalize(email: String) = email.trim().lowercase(Locale.ROOT)
    private fun invalidCredentials() = ApiFailure(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Invalid credentials.")
    private fun invalidChallenge() = ApiFailure(HttpStatus.BAD_REQUEST, "INVALID_CHALLENGE", "Invalid or expired challenge.")
}
