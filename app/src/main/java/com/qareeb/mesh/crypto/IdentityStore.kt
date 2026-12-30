package com.qareeb.mesh.crypto

import android.content.Context
import android.content.SharedPreferences
import com.qareeb.mesh.mesh.MeshConstants
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

data class LocalIdentity(
    val deviceId: String,
    val nickname: String,
    val publicKeyBase64: String,
    val privateKeyBase64: String,
    val maxHops: Int,
    val autoPlayWalkieTalkie: Boolean,
    val onboardingComplete: Boolean
) {
    val fingerprint: String
        get() = CryptoManager.publicKeyFingerprint(publicKeyBase64)
}

class IdentityStore(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("qareeb_identity_v1", Context.MODE_PRIVATE)

    private val _identity = MutableStateFlow(loadOrCreateIdentity())
    val identity: StateFlow<LocalIdentity> = _identity.asStateFlow()

    private fun loadOrCreateIdentity(): LocalIdentity {
        var deviceId = prefs.getString(KEY_DEVICE_ID, null)
        var pubKey = prefs.getString(KEY_PUBLIC_KEY, null)
        var privKey = prefs.getString(KEY_PRIVATE_KEY, null)

        if (deviceId.isNullOrBlank() || pubKey.isNullOrBlank() || privKey.isNullOrBlank()) {
            deviceId = UUID.randomUUID().toString().replace("-", "").take(12).uppercase()
            val pair = CryptoManager.generateKeyPair()
            pubKey = pair.publicKeyBase64
            privKey = pair.privateKeyBase64
            prefs.edit()
                .putString(KEY_DEVICE_ID, deviceId)
                .putString(KEY_PUBLIC_KEY, pubKey)
                .putString(KEY_PRIVATE_KEY, privKey)
                .apply()
        }

        val nickname = prefs.getString(KEY_NICKNAME, "") ?: ""
        val maxHops = prefs.getInt(KEY_MAX_HOPS, MeshConstants.DEFAULT_TTL)
            .coerceIn(1, MeshConstants.MAX_TTL)
        val autoPlay = prefs.getBoolean(KEY_AUTO_PLAY_PTT, true)
        val onboardingDone = prefs.getBoolean(KEY_ONBOARDING_DONE, nickname.isNotBlank())

        return LocalIdentity(
            deviceId = deviceId,
            nickname = nickname.ifBlank { "مستخدم-${deviceId.take(4)}" },
            publicKeyBase64 = pubKey,
            privateKeyBase64 = privKey,
            maxHops = maxHops,
            autoPlayWalkieTalkie = autoPlay,
            onboardingComplete = onboardingDone
        )
    }

    fun updateNickname(newNickname: String) {
        val cleaned = newNickname.trim().take(28)
        if (cleaned.isEmpty()) return
        prefs.edit()
            .putString(KEY_NICKNAME, cleaned)
            .putBoolean(KEY_ONBOARDING_DONE, true)
            .apply()
        _identity.value = _identity.value.copy(
            nickname = cleaned,
            onboardingComplete = true
        )
    }

    fun updateMaxHops(hops: Int) {
        val clamped = hops.coerceIn(1, MeshConstants.MAX_TTL)
        prefs.edit().putInt(KEY_MAX_HOPS, clamped).apply()
        _identity.value = _identity.value.copy(maxHops = clamped)
    }

    fun updateAutoPlayWalkieTalkie(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_PLAY_PTT, enabled).apply()
        _identity.value = _identity.value.copy(autoPlayWalkieTalkie = enabled)
    }

    private companion object {
        const val KEY_DEVICE_ID = "device_id"
        const val KEY_NICKNAME = "nickname"
        const val KEY_PUBLIC_KEY = "public_key"
        const val KEY_PRIVATE_KEY = "private_key"
        const val KEY_MAX_HOPS = "max_hops"
        const val KEY_AUTO_PLAY_PTT = "auto_play_ptt"
        const val KEY_ONBOARDING_DONE = "onboarding_done"
    }
}
