package kh.bhaddict.users

import jakarta.validation.Valid
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import org.springframework.http.HttpStatus
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.*
import java.security.Principal
import java.util.UUID

data class LocationNames(
    @field:NotBlank @field:Size(max = 160) val nameEn: String,
    @field:NotBlank @field:Size(max = 160) val nameKm: String
)

@RestController
@RequestMapping("/api/v1")
class UserController(private val service: UserService) {
    @GetMapping("/me")
    fun profile(principal: Principal): ProfileResponse = service.profile(principal.accountId())

    @PatchMapping("/me")
    fun updateProfile(principal: Principal, @Valid @RequestBody input: ProfilePatch): ProfileResponse =
        service.updateProfile(principal.accountId(), input)

    @GetMapping("/locations")
    fun locations(@RequestParam parentId: UUID?): List<LocationResponse> = service.locations(parentId)

    @PostMapping("/admin/locations")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('ADMIN')")
    fun addLocation(@Valid @RequestBody input: LocationCreate): LocationResponse = service.addLocation(input)

    @GetMapping("/admin/locations")
    @PreAuthorize("hasRole('ADMIN')")
    fun adminLocations(@RequestParam parentId: UUID?) = service.locations(parentId)

    @GetMapping("/admin/locations/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    fun adminLocation(@PathVariable id: UUID) = service.locationDetails(id)

    @PatchMapping("/admin/locations/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    fun renameLocation(@PathVariable id: UUID, @Valid @RequestBody input: LocationNames) = service.renameLocation(id, input)

    @DeleteMapping("/admin/locations/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    fun deleteLocation(@PathVariable id: UUID) = service.deleteLocation(id)

    @GetMapping("/me/addresses")
    fun addresses(principal: Principal): List<AddressResponse> = service.addresses(principal.accountId())

    @GetMapping("/me/addresses/{id}")
    fun address(principal: Principal, @PathVariable id: UUID): AddressResponse = service.address(principal.accountId(), id)

    @PostMapping("/me/addresses")
    @ResponseStatus(HttpStatus.CREATED)
    fun createAddress(principal: Principal, @Valid @RequestBody input: AddressRequest): AddressResponse =
        service.createAddress(principal.accountId(), input)

    @PatchMapping("/me/addresses/{id}")
    fun updateAddress(principal: Principal, @PathVariable id: UUID, @Valid @RequestBody input: AddressRequest): AddressResponse =
        service.updateAddress(principal.accountId(), id, input)

    @DeleteMapping("/me/addresses/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun deleteAddress(principal: Principal, @PathVariable id: UUID) {
        service.deleteAddress(principal.accountId(), id)
    }

    private fun Principal.accountId() = UUID.fromString(name)
}
