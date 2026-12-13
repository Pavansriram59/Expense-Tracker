package com.financetracker.core.network

import com.financetracker.BuildConfig
import kotlinx.serialization.Serializable
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkModuleTest {
    @Serializable
    private data class Payload(val status: String)

    private val client = NetworkModule.provideOkHttpClient()
    private val retrofit = NetworkModule.provideRetrofit(client)

    @Test
    fun `Retrofit preserves the configured base URL and uses the provided client`() {
        val url = retrofit.baseUrl()
        assertEquals(BuildConfig.API_BASE_URL.toHttpUrl(), url)
        assertTrue(url.encodedPath.endsWith("/"))
        assertEquals("", url.username)
        assertEquals("", url.password)
        assertNull(url.query)
        assertNull(url.fragment)
        assertSame(client, retrofit.callFactory())
    }

    @Test
    fun `only debug builds can use a local HTTP backend`() {
        val url = retrofit.baseUrl()
        if (!url.isHttps) {
            assertTrue(BuildConfig.DEBUG)
            assertTrue(url.host in setOf("10.0.2.2", "127.0.0.1", "localhost"))
        }
        assertFalse(client.followSslRedirects)
    }

    @Test
    fun `JSON from a newer backend can contain fields the client does not know`() {
        val converter = retrofit.responseBodyConverter<Payload>(Payload::class.java, emptyArray())
        val body = """{"status":"ok","additionalField":true}""".toResponseBody()
        body.use { assertEquals(Payload("ok"), converter.convert(it)) }
    }
}
