package app.flint.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** 登录后的身份。密码用来在令牌过期后自动续登，整份数据加密后才落盘。 */
@Serializable
data class Account(
    val server: String,
    val username: String,
    val password: String,
    val userId: String,
    val isAdmin: Boolean,
    val token: String,
    val subsonicSalt: String,
    val subsonicToken: String,
)

/** 保存登录身份的地方。抽成接口，单元测试不需要安卓环境。 */
interface AccountStore {
    fun load(): Account?
    fun save(account: Account?)
}

class Session(private val store: AccountStore) {
    private val state = MutableStateFlow(store.load())
    val account: StateFlow<Account?> = state

    @Synchronized
    fun set(account: Account?) {
        state.value = account
        store.save(account)
    }

    /** 服务端每次响应都会续发令牌，只留在内存里，不必每次加密落盘。 */
    @Synchronized
    fun refreshToken(token: String, server: String, username: String) {
        val current = state.value ?: return
        if (current.server == server && current.username == username) state.value = current.copy(token = token)
    }
}

class KeystoreAccountStore(context: Context) : AccountStore {
    private val prefs = context.getSharedPreferences("account", Context.MODE_PRIVATE)

    override fun load(): Account? {
        val saved = prefs.getString("data", null) ?: return null
        // 换机恢复或清除锁屏后密钥会失效，此时当作没登录过
        return runCatching {
            val (iv, data) = saved.split(':').map { Base64.decode(it, Base64.NO_WRAP) }
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
            Json.decodeFromString<Account>(cipher.doFinal(data).decodeToString())
        }.getOrNull()
    }

    override fun save(account: Account?) {
        if (account == null) {
            prefs.edit().clear().apply()
            return
        }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val data = cipher.doFinal(Json.encodeToString(account).encodeToByteArray())
        val saved = listOf(cipher.iv, data).joinToString(":") { Base64.encodeToString(it, Base64.NO_WRAP) }
        prefs.edit().putString("data", saved).apply()
    }

    private fun key(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply { init(spec) }.generateKey()
    }

    private companion object {
        const val ALIAS = "flint-account"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
