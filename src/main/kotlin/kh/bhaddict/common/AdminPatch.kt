package kh.bhaddict.common

import jakarta.validation.Validator
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Component
import tools.jackson.core.JacksonException
import tools.jackson.databind.ObjectMapper
import tools.jackson.databind.node.ObjectNode

@Component
class AdminPatch(private val mapper: ObjectMapper, private val validator: Validator) {
    fun <T : Any> apply(current: T, changes: ObjectNode, nullableFields: Set<String> = emptySet()): T {
        val merged: ObjectNode = mapper.valueToTree(current)
        for ((name, value) in changes.properties()) {
            if (!merged.has(name) || (value.isNull && name !in nullableFields)) {
                throw invalid("Field $name cannot be set to that value.")
            }
            merged.set(name, value)
        }
        val input = try {
            mapper.treeToValue(merged, current.javaClass)
        } catch (_: JacksonException) {
            throw invalid("The update contains an invalid field value.")
        }
        val violations = validator.validate(input)
        if (violations.isNotEmpty()) throw invalid(
            violations.sortedBy { it.propertyPath.toString() }.joinToString(", ") { "${it.propertyPath} ${it.message}" }
        )
        return input
    }

    private fun invalid(message: String) = ApiFailure(HttpStatus.BAD_REQUEST, "INVALID_UPDATE", message)
}
