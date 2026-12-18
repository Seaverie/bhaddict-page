package kh.bhaddict.users

import kh.bhaddict.auth.Account
import kh.bhaddict.auth.AccountRepository
import kh.bhaddict.auth.PhoneTrust
import kh.bhaddict.common.ApiFailure
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.util.UUID

@Service
class UserService(
    private val accounts: AccountRepository,
    private val profiles: ProfileRepository,
    private val addresses: AddressRepository,
    private val locations: LocationRepository,
    private val clock: Clock,
    private val phoneTrust: PhoneTrust
) {
    @Transactional(readOnly = true)
    fun profile(id: UUID): ProfileResponse = profileResponse(
        accounts.findById(id).orElseThrow { missing("ACCOUNT_NOT_FOUND") },
        profiles.findById(id).orElse(null)
    )

    @Transactional
    fun updateProfile(id: UUID, patch: ProfilePatch): ProfileResponse {
        val account = accounts.lockById(id) ?: throw missing("ACCOUNT_NOT_FOUND")
        val profile = profiles.findById(id).orElse(null) ?: CustomerProfile(id, null, "en")
        patch.displayName?.let { profile.displayName = it.trim().ifBlank { null } }
        patch.language?.let { profile.language = it }
        return profileResponse(account, profiles.save(profile))
    }

    @Transactional(readOnly = true)
    fun locations(parentId: UUID?): List<LocationResponse> {
        if (parentId != null && !locations.existsById(parentId)) throw missing("LOCATION_NOT_FOUND")
        return locations.findByParentIdOrderByCode(parentId).map { it.toResponse() }
    }

    @Transactional(readOnly = true)
    fun locationDetails(id: UUID): LocationResponse = location(id).toResponse()

    @Transactional
    fun renameLocation(id: UUID, names: LocationNames): LocationResponse {
        val entry = location(id)
        entry.nameEn = names.nameEn.trim()
        entry.nameKm = names.nameKm.trim()
        return entry.toResponse()
    }

    @Transactional
    fun deleteLocation(id: UUID) {
        val entry = location(id)
        if (locations.existsByParentId(id) || addresses.existsByCommuneId(id)) throw locationInUse()
        try {
            locations.delete(entry)
            locations.flush()
        } catch (_: DataIntegrityViolationException) {
            throw locationInUse()
        }
    }

    private fun locationInUse() =
        ApiFailure(HttpStatus.CONFLICT, "LOCATION_IN_USE", "The location has children or saved addresses.")

    @Transactional
    fun addLocation(input: LocationCreate): LocationResponse {
        val parentLevel = input.parentId?.let { location(it).level }
        val expected = when (input.level) {
            LocationLevel.PROVINCE -> null
            LocationLevel.DISTRICT -> LocationLevel.PROVINCE
            LocationLevel.COMMUNE -> LocationLevel.DISTRICT
        }
        if (parentLevel != expected) throw invalidHierarchy()
        val location = Location(UUID.randomUUID(), input.parentId, input.level, input.code, input.nameEn.trim(), input.nameKm.trim())
        return try {
            locations.saveAndFlush(location).toResponse()
        } catch (_: DataIntegrityViolationException) {
            throw ApiFailure(HttpStatus.CONFLICT, "LOCATION_EXISTS", "This location code already exists.")
        }
    }

    @Transactional(readOnly = true)
    fun addresses(account: UUID): List<AddressResponse> =
        addresses.findByAccountIdOrderByCreatedAtAscIdAsc(account).map { response(it, hierarchy(it.communeId)) }

    @Transactional
    fun createAddress(account: UUID, input: AddressRequest): AddressResponse {
        val hierarchy = validate(input)
        val entry = CustomerAddress(UUID.randomUUID(), account, input.communeId, input.recipientName.trim(),
            kh.bhaddict.common.canonicalCambodianPhone(input.recipientPhone), input.addressLine.trim(), clock.instant())
        return response(addresses.save(entry), hierarchy)
    }

    @Transactional
    fun updateAddress(account: UUID, id: UUID, input: AddressRequest): AddressResponse {
        val entry = ownedAddress(account, id)
        val hierarchy = validate(input)
        entry.communeId = input.communeId
        entry.recipientName = input.recipientName.trim()
        val phone = kh.bhaddict.common.canonicalCambodianPhone(input.recipientPhone)
        if (phone != entry.recipientPhone) phoneTrust.recordAddressPhoneChange(account, phone)
        entry.recipientPhone = phone
        entry.addressLine = input.addressLine.trim()
        return response(entry, hierarchy)
    }

    @Transactional
    fun deleteAddress(account: UUID, id: UUID) {
        addresses.delete(ownedAddress(account, id))
    }

    @Transactional(readOnly = true)
    fun address(account: UUID, id: UUID): AddressResponse {
        val entry = ownedAddress(account, id)
        return response(entry, hierarchy(entry.communeId))
    }

    @Transactional(readOnly = true)
    fun addressLocation(input: AddressRequest): AddressLocation = validate(input).let {
        AddressLocation(it.province.toResponse(), it.district.toResponse(), it.commune.toResponse())
    }

    private fun ownedAddress(account: UUID, id: UUID) =
        addresses.findByIdAndAccountId(id, account) ?: throw missing("ADDRESS_NOT_FOUND")

    private data class Hierarchy(val province: Location, val district: Location, val commune: Location)

    private fun hierarchy(communeId: UUID): Hierarchy {
        val commune = location(communeId)
        if (commune.level != LocationLevel.COMMUNE) throw invalidHierarchy()
        val district = location(commune.parentId ?: throw invalidHierarchy())
        val province = location(district.parentId ?: throw invalidHierarchy())
        if (district.level != LocationLevel.DISTRICT || province.level != LocationLevel.PROVINCE) throw invalidHierarchy()
        return Hierarchy(province, district, commune)
    }

    private fun validate(input: AddressRequest): Hierarchy = hierarchy(input.communeId).also {
        if (it.district.id != input.districtId || it.province.id != input.provinceId) throw invalidHierarchy()
    }

    private fun location(id: UUID) = locations.findById(id).orElseThrow { missing("LOCATION_NOT_FOUND") }

    private fun profileResponse(account: Account, profile: CustomerProfile?) =
        ProfileResponse(account.id, account.email, account.role, profile?.displayName, profile?.language ?: "en",
            account.verifiedPhone, account.phoneVerifiedAt != null, account.phoneVerifiedAt)

    private fun response(entry: CustomerAddress, hierarchy: Hierarchy) = AddressResponse(
        entry.id, hierarchy.province.toResponse(), hierarchy.district.toResponse(), hierarchy.commune.toResponse(),
        entry.recipientName, entry.recipientPhone, entry.addressLine
    )

    private fun Location.toResponse() = LocationResponse(id, parentId, level, code, nameEn, nameKm)
    private fun missing(code: String) = ApiFailure(HttpStatus.NOT_FOUND, code, "The requested record was not found.")
    private fun invalidHierarchy() = ApiFailure(HttpStatus.BAD_REQUEST, "INVALID_LOCATION_HIERARCHY", "Select a valid province, district and commune.")
}
