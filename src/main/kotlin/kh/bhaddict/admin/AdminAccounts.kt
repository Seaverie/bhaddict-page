package kh.bhaddict.admin

import kh.bhaddict.auth.Account
import kh.bhaddict.auth.AccountRepository
import kh.bhaddict.auth.AccountResponse
import kh.bhaddict.auth.Role
import kh.bhaddict.auth.RefreshRepository
import kh.bhaddict.catalog.PageResponse
import kh.bhaddict.common.ApiFailure
import kh.bhaddict.common.DatabaseSql
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.ApplicationArguments
import org.springframework.boot.ApplicationRunner
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Sort
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.stereotype.Component
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.util.Locale
import java.util.UUID

data class RoleChange(val role: Role)

@Service
class AdminAccounts(
    private val accounts: AccountRepository, private val refresh: RefreshRepository,
    private val passwordEncoder: PasswordEncoder, private val jdbc: JdbcTemplate, private val db: DatabaseSql,
    private val clock: Clock, private val protection: kh.bhaddict.common.DataProtection
) {
    @Transactional(readOnly = true)
    fun list(page: Int): PageResponse<AccountResponse> {
        if (page !in 0..10000) throw ApiFailure(HttpStatus.BAD_REQUEST, "INVALID_PAGE", "Invalid page.")
        val result = accounts.findAll(PageRequest.of(page, 50, Sort.by("email")))
        return PageResponse(result.content.map { it.response() }, page, result.size, result.totalElements)
    }

    @Transactional(readOnly = true)
    fun account(id: UUID): AccountResponse = accounts.findById(id).orElseThrow { missing() }.response()

    @Transactional
    fun changeRole(id: UUID, role: Role): AccountResponse {
        lockAdminControl()
        val account = accounts.lockById(id) ?: throw missing()
        if (account.role == role) return account.response()
        if (account.role == Role.ADMIN && role != Role.ADMIN && admins() <= 1L) {
            throw ApiFailure(HttpStatus.CONFLICT, "LAST_ADMIN", "The store requires at least one administrator.")
        }
        account.role = role
        account.tokenVersion += 1
        refresh.revokeAll(account.id, clock.instant())
        return account.response()
    }

    @Transactional
    fun bootstrap(email: String, password: String) {
        lockAdminControl()
        if (admins() > 0L) return
        val normalized = email.trim().lowercase(Locale.ROOT)
        require(normalized.length <= 254 && BOOTSTRAP_EMAIL.matches(normalized)) { "Invalid bootstrap admin email" }
        require(password.length >= 12 && password.toByteArray(Charsets.UTF_8).size <= 72) { "Invalid bootstrap admin password length" }
        val lookup = protection.lookup("email", normalized)
        check(accounts.findByEmailLookup(lookup) == null) { "Bootstrap admin email already belongs to an account" }
        accounts.saveAndFlush(Account(UUID.randomUUID(), normalized, checkNotNull(passwordEncoder.encode(password)), Role.ADMIN,
            emailLookup = lookup))
    }

    private fun lockAdminControl() {
        jdbc.queryForObject("SELECT id FROM admin_control WHERE id = 1${db.lock}", Int::class.java)
    }

    private fun admins() = checkNotNull(jdbc.queryForObject("SELECT count(*) FROM account WHERE role = 'ADMIN'", Long::class.java))
    private fun Account.response() = AccountResponse(id, email, role)
    private fun missing() = ApiFailure(HttpStatus.NOT_FOUND, "ACCOUNT_NOT_FOUND", "The account was not found.")

    private companion object { val BOOTSTRAP_EMAIL = Regex("[^@\\s]+@[^@\\s]+\\.[^@\\s]+") }
}

@Component
class InitialAdmin(
    private val accounts: AdminAccounts,
    @param:Value("\${bhaddict.admin.bootstrap-email:}") private val email: String,
    @param:Value("\${bhaddict.admin.bootstrap-password:}") private val password: String
) : ApplicationRunner {
    override fun run(args: ApplicationArguments) {
        if (email.isBlank() && password.isEmpty()) return
        require(email.isNotBlank() && password.isNotEmpty()) { "Configure both bootstrap admin settings" }
        accounts.bootstrap(email, password)
    }
}
