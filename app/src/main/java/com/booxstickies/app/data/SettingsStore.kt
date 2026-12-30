package com.booxstickies.app.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

enum class SmtpSecurityMode {
    STARTTLS,
    SSL_TLS
}

data class AppSettings(
    val recipientEmail: String = "",
    val senderEmail: String = "",
    val smtpHost: String = "smtp.gmail.com",
    val smtpPort: Int = 587,
    val smtpSecurityMode: SmtpSecurityMode = SmtpSecurityMode.STARTTLS,
    val smtpUsername: String = "",
    val smtpPassword: String = "",
    val subjectPrefix: String = "[Sticky Note]",
    val ocrLanguageTag: String = "en-US",
    val stylusOnlyDefault: Boolean = false
) {
    fun isEmailConfigured(): Boolean {
        return recipientEmail.isNotBlank() &&
            smtpHost.isNotBlank() &&
            smtpPort in 1..65535 &&
            smtpUsername.isNotBlank() &&
            smtpPassword.isNotBlank()
    }

    fun effectiveSenderEmail(): String =
        senderEmail.trim().ifEmpty { smtpUsername.trim() }
}

/**
 * Persists user settings and SMTP credentials using AndroidX EncryptedSharedPreferences,
 * with a safe fallback to private SharedPreferences if a device ROM lacks Keystore support.
 */
class SettingsStore(context: Context) {

    private val prefs: SharedPreferences = createSecurePrefs(context.applicationContext)

    fun load(): AppSettings {
        val modeName = prefs.getString(KEY_SMTP_SECURITY, SmtpSecurityMode.STARTTLS.name)
            ?: SmtpSecurityMode.STARTTLS.name
        val securityMode = runCatching { SmtpSecurityMode.valueOf(modeName) }
            .getOrDefault(SmtpSecurityMode.STARTTLS)

        return AppSettings(
            recipientEmail = prefs.getString(KEY_RECIPIENT_EMAIL, "").orEmpty(),
            senderEmail = prefs.getString(KEY_SENDER_EMAIL, "").orEmpty(),
            smtpHost = prefs.getString(KEY_SMTP_HOST, "smtp.gmail.com").orEmpty(),
            smtpPort = prefs.getInt(KEY_SMTP_PORT, 587),
            smtpSecurityMode = securityMode,
            smtpUsername = prefs.getString(KEY_SMTP_USERNAME, "").orEmpty(),
            smtpPassword = prefs.getString(KEY_SMTP_PASSWORD, "").orEmpty(),
            subjectPrefix = prefs.getString(KEY_SUBJECT_PREFIX, "[Sticky Note]").orEmpty()
                .ifBlank { "[Sticky Note]" },
            ocrLanguageTag = prefs.getString(KEY_OCR_LANGUAGE, "en-US").orEmpty()
                .ifBlank { "en-US" },
            stylusOnlyDefault = prefs.getBoolean(KEY_STYLUS_ONLY, false)
        )
    }

    fun save(settings: AppSettings) {
        prefs.edit()
            .putString(KEY_RECIPIENT_EMAIL, settings.recipientEmail.trim())
            .putString(KEY_SENDER_EMAIL, settings.senderEmail.trim())
            .putString(KEY_SMTP_HOST, settings.smtpHost.trim())
            .putInt(KEY_SMTP_PORT, settings.smtpPort)
            .putString(KEY_SMTP_SECURITY, settings.smtpSecurityMode.name)
            .putString(KEY_SMTP_USERNAME, settings.smtpUsername.trim())
            .putString(KEY_SMTP_PASSWORD, settings.smtpPassword)
            .putString(KEY_SUBJECT_PREFIX, settings.subjectPrefix.trim().ifBlank { "[Sticky Note]" })
            .putString(KEY_OCR_LANGUAGE, settings.ocrLanguageTag.trim().ifBlank { "en-US" })
            .putBoolean(KEY_STYLUS_ONLY, settings.stylusOnlyDefault)
            .apply()
    }

    companion object {
        private const val PREFS_FILE = "boox_stickies_secure_settings"
        private const val FALLBACK_PREFS_FILE = "boox_stickies_settings"

        private const val KEY_RECIPIENT_EMAIL = "recipient_email"
        private const val KEY_SENDER_EMAIL = "sender_email"
        private const val KEY_SMTP_HOST = "smtp_host"
        private const val KEY_SMTP_PORT = "smtp_port"
        private const val KEY_SMTP_SECURITY = "smtp_security"
        private const val KEY_SMTP_USERNAME = "smtp_username"
        private const val KEY_SMTP_PASSWORD = "smtp_password"
        private const val KEY_SUBJECT_PREFIX = "subject_prefix"
        private const val KEY_OCR_LANGUAGE = "ocr_language"
        private const val KEY_STYLUS_ONLY = "stylus_only"

        private fun createSecurePrefs(context: Context): SharedPreferences {
            return runCatching {
                val masterKey = MasterKey.Builder(context)
                    .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                    .build()
                EncryptedSharedPreferences.create(
                    context,
                    PREFS_FILE,
                    masterKey,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
                )
            }.getOrElse {
                context.getSharedPreferences(FALLBACK_PREFS_FILE, Context.MODE_PRIVATE)
            }
        }
    }
}
