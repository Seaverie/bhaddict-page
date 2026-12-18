package kh.bhaddict.common

import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.ErrorResponse
import org.springframework.security.access.AccessDeniedException
import org.slf4j.LoggerFactory
import tools.jackson.databind.ObjectMapper
import java.util.UUID

data class ApiError(val code: String, val message: String, val requestId: String, val fieldErrors: List<FieldIssue> = emptyList())
data class FieldIssue(val field: String, val message: String)

class ApiFailure(val status: HttpStatus, val code: String, override val message: String) : RuntimeException(message)

@RestControllerAdvice
class ApiErrors {
    private val logger = LoggerFactory.getLogger(javaClass)
    @ExceptionHandler(ApiFailure::class)
    fun business(error: ApiFailure, request: HttpServletRequest): ResponseEntity<ApiError> =
        ResponseEntity.status(error.status).body(record(request, error.code, error.message, error))

    @ExceptionHandler(MethodArgumentNotValidException::class)
    fun validation(error: MethodArgumentNotValidException, request: HttpServletRequest): ResponseEntity<ApiError> =
        ResponseEntity.badRequest().body(record(request,
            "INVALID_REQUEST", "Check the request fields.", error,
            error.bindingResult.fieldErrors.map { FieldIssue(it.field, it.defaultMessage ?: "Invalid value.") }
        ))

    @ExceptionHandler(HttpMessageNotReadableException::class)
    fun malformed(error: HttpMessageNotReadableException, request: HttpServletRequest): ResponseEntity<ApiError> =
        ResponseEntity.badRequest().body(record(request, "INVALID_REQUEST", "Malformed request body.", error))

    @ExceptionHandler(AccessDeniedException::class)
    fun denied(error: AccessDeniedException, request: HttpServletRequest): ResponseEntity<ApiError> = ResponseEntity.status(HttpStatus.FORBIDDEN)
        .body(record(request, "FORBIDDEN", "Access denied.", error))

    @ExceptionHandler(Exception::class)
    fun other(error: Exception, request: HttpServletRequest): ResponseEntity<ApiError> {
        val id = requestId(request)
        val status = (error as? ErrorResponse)?.statusCode
        if (status != null && status.is4xxClientError) {
            val response = HttpStatus.resolve(status.value())
            return ResponseEntity.status(status.value())
                .body(record(request, response?.name ?: "INVALID_REQUEST", response?.reasonPhrase ?: "Invalid request.", error))
        }
        if (request.getAttribute(RequestLogFilter.ENABLED) != true) logger.error("Request {} failed ({})", id, error.javaClass.simpleName)
        return ResponseEntity.internalServerError().body(record(request, "INTERNAL_ERROR", "The request could not be completed.", error))
    }

    companion object {
        private const val REQUEST_ID = "bhaddict.requestId"
        internal const val DIAGNOSTIC = "bhaddict.errorDiagnostic"
        internal data class Diagnostic(val code: String, val type: String?, val message: String, val fields: List<String>)

        private fun record(request: HttpServletRequest, code: String, message: String, error: Throwable?,
                           fields: List<FieldIssue> = emptyList()): ApiError {
            val safeMessage = if (code == "INVALID_UPDATE") "The update contains an invalid field." else RequestLogFilter.redact(message)
            request.setAttribute(DIAGNOSTIC, Diagnostic(code, error?.javaClass?.simpleName, safeMessage, fields.map { it.field }))
            return ApiError(code, message, requestId(request), fields)
        }

        fun requestId(request: HttpServletRequest): String =
            request.getAttribute(REQUEST_ID) as? String ?: UUID.randomUUID().toString().also {
                request.setAttribute(REQUEST_ID, it)
            }

        fun write(
            mapper: ObjectMapper, request: HttpServletRequest, response: HttpServletResponse,
            status: HttpStatus, code: String, message: String, error: Throwable? = null
        ) {
            response.status = status.value()
            response.contentType = "application/json"
            mapper.writeValue(response.outputStream, record(request, code, message, error))
        }
    }
}
