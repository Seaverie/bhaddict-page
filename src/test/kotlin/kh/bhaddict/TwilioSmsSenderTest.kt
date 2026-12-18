package kh.bhaddict

import kh.bhaddict.common.ApiFailure
import kh.bhaddict.notifications.TwilioSmsSender
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.nio.ByteBuffer
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Flow
import java.util.concurrent.TimeUnit

class TwilioSmsSenderTest {
    @Test
    fun `builds a form request without contacting the provider`() {
        val account = "AC" + "a".repeat(32)
        val service = "MG" + "b".repeat(32)
        val request = TwilioSmsSender(account, "test-only", service).request("+85512345678", "A & B")
        assertEquals("api.twilio.com", request.uri().host)
        assertEquals("/2010-04-01/Accounts/$account/Messages.json", request.uri().path)
        assertEquals("POST", request.method())
        assertTrue(request.headers().firstValue("Authorization").orElseThrow().startsWith("Basic "))
        val body = StringBuilder()
        val done = CompletableFuture<String>()
        request.bodyPublisher().orElseThrow().subscribe(object : Flow.Subscriber<ByteBuffer> {
            override fun onSubscribe(subscription: Flow.Subscription) = subscription.request(Long.MAX_VALUE)
            override fun onNext(item: ByteBuffer) {
                val bytes = ByteArray(item.remaining()).also { item.get(it) }
                body.append(bytes.toString(Charsets.UTF_8))
            }
            override fun onError(error: Throwable) { done.completeExceptionally(error) }
            override fun onComplete() { done.complete(body.toString()) }
        })
        assertEquals("To=%2B85512345678&Body=A+%26+B&MessagingServiceSid=$service", done.get(5, TimeUnit.SECONDS))
    }

    @Test
    fun `missing provider configuration produces a safe service unavailable error`() {
        val error = assertThrows(ApiFailure::class.java) {
            TwilioSmsSender("", "", "").request("+85512345678", "test")
        }
        assertEquals("SMS_UNAVAILABLE", error.code)
    }
}
