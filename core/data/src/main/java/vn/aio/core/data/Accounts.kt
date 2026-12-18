package vn.aio.core.data

import vn.aio.core.provider.Account
import vn.aio.core.storage.SecureStore

/**
 * Provider sessions on this device. Tokens are encrypted with the Android Keystore (SecureStore);
 * there is no AIO TV account and nothing is uploaded anywhere. Each provider gets its own key
 * prefix, so the Google sign-in, the YouTube OAuth grant and the Stremio session stay separate
 * and can be removed one by one.
 */
class Accounts(private val secure: SecureStore) {
    fun saveSession(account: Account, token: String, refresh: String? = null) {
        val p = account.providerId
        secure.put("$p.token", token)
        secure.put("$p.refresh", refresh)
        secure.put("$p.name", account.displayName)
        secure.put("$p.server", account.server)
    }

    fun account(providerId: String): Account? =
        secure.get("$providerId.name")?.let { Account(providerId, it, secure.get("$providerId.server")) }

    fun token(providerId: String): String? = secure.get("$providerId.token")
    fun refreshToken(providerId: String): String? = secure.get("$providerId.refresh")

    fun signOut(providerId: String) = secure.remove("$providerId.")
}
