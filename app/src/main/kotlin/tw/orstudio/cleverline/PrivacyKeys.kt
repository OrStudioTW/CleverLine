package tw.orstudio.cleverline

import java.security.MessageDigest

/** Same SHA-256/UTF-8 storage format as earlier releases; never store raw identifiers. */
internal object PrivacyKeys {
    fun hash(value: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        val hex = "0123456789abcdef"
        return buildString(64) {
            for (byte in bytes) {
                val value = byte.toInt() and 255
                append(hex[value ushr 4])
                append(hex[value and 15])
            }
        }
    }
}
