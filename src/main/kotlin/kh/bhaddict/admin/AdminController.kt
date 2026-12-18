package kh.bhaddict.admin

import jakarta.validation.Valid
import kh.bhaddict.users.ProfilePatch
import kh.bhaddict.users.UserService

import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.*
import java.time.LocalDate
import java.util.UUID

@RestController
@RequestMapping("/api/v1/admin")
@PreAuthorize("hasRole('ADMIN')")
class AdminController(
    private val users: AdminAccounts, private val audit: AdminAudit, private val sales: SalesReport,
    private val profiles: UserService
) {
    @GetMapping("/users")
    fun users(@RequestParam(defaultValue = "0") page: Int) = users.list(page)

    @GetMapping("/users/{id}")
    fun account(@PathVariable id: UUID) = users.account(id)

    @PatchMapping("/users/{id}")
    fun updateProfile(@PathVariable id: UUID, @Valid @RequestBody input: ProfilePatch) = profiles.updateProfile(id, input)

    @PutMapping("/users/{id}/role")
    fun changeRole(@PathVariable id: UUID, @RequestBody change: RoleChange) = users.changeRole(id, change.role)

    @GetMapping("/audit-events")
    fun audit(@RequestParam(defaultValue = "9223372036854775807") before: Long) = audit.list(before)

    @GetMapping("/reports/sales")
    fun sales(@RequestParam from: LocalDate, @RequestParam to: LocalDate, @RequestParam(defaultValue = "DAY") groupBy: SalesGrouping) =
        sales.report(from, to, groupBy)
}
