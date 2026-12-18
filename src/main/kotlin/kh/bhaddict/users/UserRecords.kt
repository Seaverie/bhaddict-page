package kh.bhaddict.users

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.Id
import jakarta.persistence.Table
import org.springframework.data.jpa.repository.JpaRepository
import java.time.Instant
import java.util.UUID

@Entity
@Table(name = "customer_profile")
class CustomerProfile(
    @Id var accountId: UUID,
    @jakarta.persistence.Convert(converter = kh.bhaddict.common.PersonalDataConverter::class)
    @Column(columnDefinition = "text") var displayName: String?,
    @Column(nullable = false, length = 2) var language: String
)

enum class LocationLevel { PROVINCE, DISTRICT, COMMUNE }

@Entity
@Table(name = "location")
class Location(
    @Id var id: UUID,
    var parentId: UUID?,
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 8) var level: LocationLevel,
    @Column(nullable = false, length = 32) var code: String,
    @Column(nullable = false, length = 160) var nameEn: String,
    @Column(nullable = false, length = 160) var nameKm: String
)

@Entity
@Table(name = "customer_address")
class CustomerAddress(
    @Id var id: UUID,
    @Column(nullable = false) var accountId: UUID,
    @Column(nullable = false) var communeId: UUID,
    @jakarta.persistence.Convert(converter = kh.bhaddict.common.PersonalDataConverter::class)
    @Column(nullable = false, columnDefinition = "text") var recipientName: String,
    @jakarta.persistence.Convert(converter = kh.bhaddict.common.PersonalDataConverter::class)
    @Column(nullable = false, columnDefinition = "text") var recipientPhone: String,
    @jakarta.persistence.Convert(converter = kh.bhaddict.common.PersonalDataConverter::class)
    @Column(nullable = false, columnDefinition = "text") var addressLine: String,
    @Column(nullable = false) var createdAt: Instant
)

interface ProfileRepository : JpaRepository<CustomerProfile, UUID>
interface LocationRepository : JpaRepository<Location, UUID> {
    fun findByParentIdOrderByCode(parentId: UUID?): List<Location>
    fun existsByParentId(parentId: UUID): Boolean
}
interface AddressRepository : JpaRepository<CustomerAddress, UUID> {
    fun existsByCommuneId(communeId: UUID): Boolean
    fun findByAccountIdOrderByCreatedAtAscIdAsc(accountId: UUID): List<CustomerAddress>
    fun findByIdAndAccountId(id: UUID, accountId: UUID): CustomerAddress?
}
