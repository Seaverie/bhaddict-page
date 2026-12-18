package kh.bhaddict.payments

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Test
import org.mockito.Mockito
import tools.jackson.databind.ObjectMapper
import java.math.BigDecimal

class BakongSingleLookupTest {
    @Test
    fun `single lookup mode parses a paid receipt without calling the bulk endpoint`() {
        val http = Mockito.mock(BakongHttp::class.java)
        val credentials = Mockito.mock(BakongCredentials::class.java)
        val md5 = "a".repeat(32)
        val fixtureCredential = "fixture-credential"
        Mockito.`when`(credentials.current()).thenReturn(fixtureCredential)
        val body = ObjectMapper().readTree("""
            {"responseCode":0,"data":{"hash":"${"b".repeat(64)}","amount":0.01,
                "currency":"USD","toAccountId":"example@devb"}}
        """.trimIndent())
        Mockito.`when`(http.check(md5, fixtureCredential)).thenReturn(BakongReply(200, body))
        val provider = BakongPaymentProvider(BakongSettings(bulkLookupEnabled = false), http, credentials)
        assertEquals(1, provider.maxBatchSize)
        val result = assertInstanceOf(PaymentCheck.Found::class.java, provider.verifyBatch(listOf(md5))[md5])
        assertEquals(BigDecimal("0.01"), result.receipt.amount)
        Mockito.verify(http).check(md5, fixtureCredential)
        Mockito.verifyNoMoreInteractions(http)
    }
}
