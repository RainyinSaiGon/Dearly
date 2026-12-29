package com.dearly.app.data.session

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow

@Singleton
class TokenStore internal constructor(private val preferences: SharedPreferences) {
    @Inject
    constructor(@ApplicationContext context: Context) : this(
        EncryptedSharedPreferences.create(
            context,
            "dearly_session",
            MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    )

    private val _expired = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** Emits when the server ends the session, not when the user signs out. */
    val expired: SharedFlow<Unit> = _expired

    fun accessToken(): String? = preferences.getString(ACCESS_TOKEN, null)
    fun refreshToken(): String? = preferences.getString(REFRESH_TOKEN, null)
    fun userId(): String? = preferences.getString(USER_ID, null)
    fun role(): String? = preferences.getString(ROLE, null)

    fun save(accessToken: String, refreshToken: String, userId: String, role: String) {
        preferences.edit()
            .putString(ACCESS_TOKEN, accessToken)
            .putString(REFRESH_TOKEN, refreshToken)
            .putString(USER_ID, userId)
            .putString(ROLE, role)
            .apply()
    }

    fun clear() {
        preferences.edit().clear().apply()
    }

    fun expire() {
        clear()
        _expired.tryEmit(Unit)
    }

    private companion object {
        const val ACCESS_TOKEN = "access_token"
        const val REFRESH_TOKEN = "refresh_token"
        const val USER_ID = "user_id"
        const val ROLE = "role"
    }
}
