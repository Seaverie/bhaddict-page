package kh.bhaddict.auth

import jakarta.persistence.*
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import java.time.Instant
import java.util.UUID

enum class Role { CUSTOMER, STAFF, ADMIN }
enum class ChallengePurpose { PHONE, GUEST_PHONE, RESET }

@Entity
@Table(name = "account")
class Account(
    @Id val id: UUID,
    @jakarta.persistence.Convert(converter = kh.bhaddict.common.PersonalDataConverter::class)
    @Column(nullable = false, columnDefinition = "text") val email: String,
    @Column(nullable = false, length = 100) var passwordHash: String,
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) var role: Role = Role.CUSTOMER,
    @jakarta.persistence.Convert(converter = kh.bhaddict.common.PersonalDataConverter::class)
    @Column(columnDefinition = "text") var verifiedPhone: String? = null,
    @Column(nullable = false) var tokenVersion: Long = 0,
    @Column(length = 64, unique = true) val emailLookup: String,
    @Column(length = 64) var phoneLookup: String? = null,
    var phoneVerifiedAt: Instant? = null
)

@Entity
@Table(name = "refresh_session")
class RefreshSession(
    @Id @Column(length = 64) val tokenHash: String,
    @Column(nullable = false) val accountId: UUID,
    @Column(nullable = false) val familyId: UUID,
    @Column(nullable = false) val expiresAt: Instant,
    var usedAt: Instant? = null,
    var revokedAt: Instant? = null
)

@Entity
@Table(name = "auth_challenge")
class AuthChallenge(
    @Id val id: UUID,
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) val purpose: ChallengePurpose,
    @jakarta.persistence.Convert(converter = kh.bhaddict.common.PersonalDataConverter::class)
    @Column(nullable = false, columnDefinition = "text") val target: String,
    val accountId: UUID?,
    @Column(length = 64) val guestBinding: String?,
    @Column(nullable = false, length = 64) val secretHash: String,
    @Column(nullable = false) var expiresAt: Instant,
    @Column(length = 64) var proofHash: String? = null,
    var verifiedAt: Instant? = null,
    @Column(length = 64) var resetPhoneLookup: String? = null,
    var consumedAt: Instant? = null,
    @Column(nullable = false) var attempts: Int = 0
)

interface AccountRepository : JpaRepository<Account, UUID> {
    fun findByEmailLookup(emailLookup: String): Account?

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Account a where a.id = :id")
    fun lockById(id: UUID): Account?
}

interface RefreshRepository : JpaRepository<RefreshSession, String> {
    @Query("select s.accountId from RefreshSession s where s.tokenHash = :hash")
    fun ownerOf(hash: String): UUID?

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from RefreshSession s where s.tokenHash = :hash")
    fun lockByHash(hash: String): RefreshSession?

    @Modifying
    @Query("update RefreshSession s set s.revokedAt = :now where s.familyId = :family and s.revokedAt is null")
    fun revokeFamily(family: UUID, now: Instant)

    @Modifying
    @Query("update RefreshSession s set s.revokedAt = :now where s.accountId = :account and s.revokedAt is null")
    fun revokeAll(account: UUID, now: Instant)
}

interface ChallengeRepository : JpaRepository<AuthChallenge, UUID> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from AuthChallenge c where c.id = :id")
    fun lockById(id: UUID): AuthChallenge?

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    fun findByProofHash(proofHash: String): AuthChallenge?

    @Modifying
    @Query("update AuthChallenge c set c.consumedAt = :now where c.accountId = :account and c.purpose = kh.bhaddict.auth.ChallengePurpose.RESET and c.consumedAt is null")
    fun consumeResets(account: UUID, now: Instant)
}
