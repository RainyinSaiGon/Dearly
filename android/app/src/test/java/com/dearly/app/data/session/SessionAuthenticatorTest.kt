package com.dearly.app.data.session

import android.app.Application
import android.content.Context
import com.google.gson.Gson
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class SessionAuthenticatorTest {
    private val server = MockWebServer()
    private val tokens = TokenStore(
        RuntimeEnvironment.getApplication().getSharedPreferences("session", Context.MODE_PRIVATE)
    ).apply { save("old", "refresh", "elder", "ELDER") }
    private val client = OkHttpClient.Builder()
        .authenticator(SessionAuthenticator(tokens, Gson(), server.url("/").toString()))
        .build()

    @After
    fun close() = server.shutdown()

    /** Returns the status of the request, and whether the session expired. */
    private fun call(path: String, vararg responses: MockResponse): Pair<Int, Boolean> = runBlocking {
        responses.forEach(server::enqueue)
        val expired = async(start = CoroutineStart.UNDISPATCHED) {
            withTimeoutOrNull(300) { tokens.expired.first() } != null
        }
        val request = Request.Builder().url(server.url(path)).header("Authorization", "Bearer old").build()
        client.newCall(request).execute().use { it.code } to expired.await()
    }

    private fun status(code: Int) = MockResponse().setResponseCode(code)

    @Test
    fun `a rejected refresh ends the session`() {
        assertEquals(401 to true, call("/medications", status(401), status(401)))
        assertEquals(null, tokens.role())
    }

    @Test
    fun `a server problem during refresh keeps the session`() {
        assertEquals(401 to false, call("/medications", status(401), status(503)))
        assertEquals("refresh", tokens.refreshToken())
    }

    @Test
    fun `a successful refresh repeats the request`() {
        val session = """{"access_token":"new","refresh_token":"next","user":{"id":"elder","role":"ELDER"}}"""
        assertEquals(200 to false, call("/medications", status(401), status(200).setBody(session), status(200)))
        assertEquals("new", tokens.accessToken())
    }

    @Test
    fun `signing out is never reported as expired`() {
        assertEquals(401 to false, call("/auth/logout", status(401)))
        assertEquals(1, server.requestCount)
    }
}
