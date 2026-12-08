package io.kottie.testkit

import io.kottie.network.LettuceRedisTransport
import io.kottie.network.RedisConfiguration
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class RedisConfigTest {

    @Test
    fun `uri redaction hides credentials`() {
        val raw = "redis://user:s3cret@localhost:6379/0"
        val redacted = LettuceRedisTransport.redactUri(raw)
        assertFalse(redacted.contains("s3cret"))
        assertTrue(redacted.contains("localhost"))
        val cfg = RedisConfiguration(uri = raw, namespace = "prod")
        assertFalse(cfg.toString().contains("s3cret"))
    }
}
