package kh.bhaddict.users

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Pattern
import jakarta.validation.constraints.Size
import kh.bhaddict.auth.Role
import java.util.UUID

data class ProfileResponse(
    val id: UUID, val email: String, val role: Role, val displayName: String?,
    val language: String, val verifiedPhone: String?, val phoneVerified: Boolean,
    val phoneVerifiedAt: java.time.Instant?
)

data class ProfilePatch(
    @field:Size(max = 100) val displayName: String? = null,
    @field:Pattern(regexp = "en|km") val language: String? = null
)

data class LocationResponse(
    val id: UUID, val parentId: UUID?, val level: LocationLevel,
    val code: String, val nameEn: String, val nameKm: String
)

data class LocationCreate(
    val parentId: UUID?,
    val level: LocationLevel,
    @field:Pattern(regexp = "[A-Za-z0-9_-]{1,32}") val code: String,
    @field:NotBlank @field:Size(max = 160) val nameEn: String,
    @field:NotBlank @field:Size(max = 160) val nameKm: String
)

data class AddressRequest(
    val provinceId: UUID,
    val districtId: UUID,
    val communeId: UUID,
    @field:NotBlank @field:Size(max = 100) val recipientName: String,
    @field:Pattern(regexp = kh.bhaddict.common.CAMBODIAN_PHONE_PATTERN) val recipientPhone: String,
    @field:NotBlank @field:Size(max = 250) val addressLine: String
)

data class AddressResponse(
    val id: UUID, val province: LocationResponse, val district: LocationResponse, val commune: LocationResponse,
    val recipientName: String, val recipientPhone: String, val addressLine: String
)
data class AddressLocation(val province: LocationResponse, val district: LocationResponse, val commune: LocationResponse)
