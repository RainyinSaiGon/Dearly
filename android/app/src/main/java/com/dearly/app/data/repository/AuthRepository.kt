package com.dearly.app.data.repository

import com.dearly.app.data.remote.DearlyApi
import com.dearly.app.data.remote.ElderLinkCodeDto
import com.dearly.app.data.remote.ElderLinkRequest
import com.dearly.app.data.remote.FcmTokenRequest
import com.dearly.app.data.remote.LogoutRequest
import com.dearly.app.data.remote.PinRequest
import com.dearly.app.data.remote.SessionRequest
import com.dearly.app.data.remote.UserDto
import com.dearly.app.data.session.TokenStore
import com.dearly.app.domain.model.UserRole
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AuthRepository @Inject constructor(
    private val api: DearlyApi,
    private val tokenStore: TokenStore
) {
    val sessionExpired: Flow<Unit> = tokenStore.expired

    suspend fun createBackendSession(role: UserRole): UserDto {
        return createBackendSession(role.name)
    }

    suspend fun resumeBackendSession(): UserDto = createBackendSession(null)

    private suspend fun createBackendSession(role: String?): UserDto {
        val firebaseUser = FirebaseAuth.getInstance().currentUser
            ?: error("Firebase user is not authenticated")
        val firebaseIdToken = firebaseUser.getIdToken(false).await().token
            ?: error("Firebase did not return an ID token")
        val session = api.createSession(SessionRequest(firebaseIdToken, role))
        tokenStore.save(session.accessToken, session.refreshToken, session.user.id, session.user.role)
        registerPhone()
        return session.user
    }

    /** Lets the server send pushes to this phone, in the form that this app version can show. */
    suspend fun registerPhone() {
        runCatching {
            val fcmToken = FirebaseMessaging.getInstance().token.await()
            api.registerFcmToken(FcmTokenRequest(fcmToken))
        }
    }

    suspend fun elders(): List<UserDto> = api.elders()

    suspend fun createElderLinkCode(): ElderLinkCodeDto = api.createElderLinkCode()

    suspend fun linkElder(code: String): UserDto = api.linkElder(ElderLinkRequest(code))

    suspend fun unlinkElder(elderId: String) = api.unlinkElder(elderId)

    suspend fun isPinSet(): Boolean = api.pinStatus().isSet

    suspend fun setPin(currentPin: String?, pin: String) = api.setPin(PinRequest(pin, currentPin))

    suspend fun removeElderPin(elderId: String) = api.removeElderPin(elderId)

    suspend fun signOut() {
        tokenStore.refreshToken()?.let { token ->
            val fcmToken = quickly { FirebaseMessaging.getInstance().token.await() }
            runCatching { api.logout(LogoutRequest(token, fcmToken)) }
        }
        // Also stops pushes to this phone if the backend could not be reached.
        quickly { FirebaseMessaging.getInstance().deleteToken().await() }
        tokenStore.clear()
        FirebaseAuth.getInstance().signOut()
    }

    /** Signing out must not hang or fail because Firebase cannot be reached. */
    private suspend fun <T> quickly(block: suspend () -> T): T? =
        runCatching { withTimeoutOrNull(5_000) { block() } }.getOrNull()

    /** The server has already ended the session, so only this phone is signed out. */
    fun forgetExpiredSession() = FirebaseAuth.getInstance().signOut()

    fun userId(): String? = tokenStore.userId()
    fun role(): String? = tokenStore.role()
    fun hasSession(): Boolean = !tokenStore.accessToken().isNullOrBlank()
}
