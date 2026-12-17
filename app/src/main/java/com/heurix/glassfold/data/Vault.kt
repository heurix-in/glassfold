package com.heurix.glassfold.data

import android.content.Context
import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom

/** Keeps which albums are locked and a salted hash of the PIN. Nothing leaves the phone. */
class Vault(ctx: Context) {
    private val sp = ctx.getSharedPreferences("vault", Context.MODE_PRIVATE)

    val locked: Set<Long>
        get() = sp.getStringSet("locked", emptySet())!!.mapNotNull { it.toLongOrNull() }.toSet()

    fun setLocked(id: Long, on: Boolean) {
        val next = locked.toMutableSet().apply { if (on) add(id) else remove(id) }
        sp.edit().putStringSet("locked", next.map { it.toString() }.toSet()).apply()
    }

    fun hasPin(): Boolean = sp.contains("pin")

    fun setPin(pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val s = Base64.encodeToString(salt, Base64.NO_WRAP)
        sp.edit().putString("salt", s).putString("pin", hash(s, pin)).apply()
    }

    fun checkPin(pin: String): Boolean {
        val s = sp.getString("salt", null) ?: return false
        return MessageDigest.isEqual(
            (sp.getString("pin", "") ?: "").toByteArray(),
            hash(s, pin).toByteArray(),
        )
    }

    private fun hash(salt: String, pin: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        val out = md.digest((salt + ":" + pin).toByteArray())
        return Base64.encodeToString(out, Base64.NO_WRAP)
    }
}
