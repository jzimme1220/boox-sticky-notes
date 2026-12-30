package com.booxstickies.app.ui

import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.booxstickies.app.BooxStickiesApp
import com.booxstickies.app.R
import com.booxstickies.app.data.AppSettings
import com.booxstickies.app.data.SmtpSecurityMode
import com.booxstickies.app.databinding.ActivitySettingsBinding
import com.booxstickies.app.eink.EInkPenBridgeFactory
import com.booxstickies.app.export.ExportResult
import kotlinx.coroutines.launch

/**
 * Simple high-contrast Settings screen for recipient email, SMTP credentials,
 * on-device ML Kit OCR model management, and BOOX stylus preferences.
 */
class SettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySettingsBinding

    private val app: BooxStickiesApp
        get() = application as BooxStickiesApp

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        populateFields(app.settingsStore.load())
        setupListeners()
        refreshOcrModelStatus()

        val bridge = EInkPenBridgeFactory.create()
        binding.tvInkBackendInfo.text = "Active Ink Backend: ${bridge.backendName}"
    }

    private fun populateFields(settings: AppSettings) {
        binding.etRecipientEmail.setText(settings.recipientEmail)
        binding.etSenderEmail.setText(settings.senderEmail)
        binding.etSmtpHost.setText(settings.smtpHost)
        binding.etSmtpPort.setText(settings.smtpPort.toString())
        when (settings.smtpSecurityMode) {
            SmtpSecurityMode.STARTTLS -> binding.rbStartTls.isChecked = true
            SmtpSecurityMode.SSL_TLS -> binding.rbSslTls.isChecked = true
        }
        binding.etSmtpUsername.setText(settings.smtpUsername)
        binding.etSmtpPassword.setText(settings.smtpPassword)
        binding.etSubjectPrefix.setText(settings.subjectPrefix)
        binding.etOcrLanguage.setText(settings.ocrLanguageTag)
        binding.cbStylusOnlyDefault.isChecked = settings.stylusOnlyDefault
    }

    private fun setupListeners() {
        binding.btnBack.setOnClickListener {
            finishWithoutAnimation()
        }

        binding.btnSave.setOnClickListener {
            val updated = readFormSettings()
            app.settingsStore.save(updated)
            Toast.makeText(this, "Settings saved", Toast.LENGTH_SHORT).show()
            finishWithoutAnimation()
        }

        binding.rgSecurityMode.setOnCheckedChangeListener { _, checkedId ->
            val currentPort = binding.etSmtpPort.text.toString().trim()
            if (checkedId == R.id.rbStartTls && (currentPort.isEmpty() || currentPort == "465")) {
                binding.etSmtpPort.setText("587")
            } else if (checkedId == R.id.rbSslTls && (currentPort.isEmpty() || currentPort == "587")) {
                binding.etSmtpPort.setText("465")
            }
        }

        binding.btnTestEmail.setOnClickListener {
            val formSettings = readFormSettings()
            app.settingsStore.save(formSettings)
            binding.btnTestEmail.isEnabled = false
            binding.tvEmailTestStatus.text = "Sending test email..."

            lifecycleScope.launch {
                val result = app.exporterRegistry.emailExporter.sendTestEmail(formSettings)
                binding.btnTestEmail.isEnabled = true
                binding.tvEmailTestStatus.text = when (result) {
                    is ExportResult.Success -> "Test email sent successfully."
                    is ExportResult.Failure -> "Failed: ${result.message}"
                }
            }
        }

        binding.btnDownloadOcrModel.setOnClickListener {
            val languageTag = binding.etOcrLanguage.text.toString().trim().ifEmpty { "en-US" }
            binding.btnDownloadOcrModel.isEnabled = false
            binding.tvOcrModelStatus.text = "Downloading $languageTag model..."

            lifecycleScope.launch {
                val result = app.ocrEngine.downloadModel(languageTag)
                binding.btnDownloadOcrModel.isEnabled = true
                binding.tvOcrModelStatus.text = if (result.isSuccess) {
                    "READY — $languageTag model cached on device."
                } else {
                    "Download failed: ${result.exceptionOrNull()?.localizedMessage ?: "Check Wi-Fi"}"
                }
            }
        }
    }

    private fun refreshOcrModelStatus() {
        val languageTag = binding.etOcrLanguage.text.toString().trim().ifEmpty { "en-US" }
        binding.tvOcrModelStatus.text = "Checking $languageTag model..."
        lifecycleScope.launch {
            val ready = app.ocrEngine.isModelReady(languageTag)
            binding.tvOcrModelStatus.text = if (ready) {
                "READY — $languageTag model cached on device."
            } else {
                "NOT DOWNLOADED — Tap button while on Wi-Fi."
            }
        }
    }

    private fun readFormSettings(): AppSettings {
        val securityMode = if (binding.rbSslTls.isChecked) {
            SmtpSecurityMode.SSL_TLS
        } else {
            SmtpSecurityMode.STARTTLS
        }
        val defaultPort = if (securityMode == SmtpSecurityMode.SSL_TLS) 465 else 587
        val port = binding.etSmtpPort.text.toString().trim().toIntOrNull() ?: defaultPort

        return AppSettings(
            recipientEmail = binding.etRecipientEmail.text.toString().trim(),
            senderEmail = binding.etSenderEmail.text.toString().trim(),
            smtpHost = binding.etSmtpHost.text.toString().trim(),
            smtpPort = port,
            smtpSecurityMode = securityMode,
            smtpUsername = binding.etSmtpUsername.text.toString().trim(),
            smtpPassword = binding.etSmtpPassword.text.toString(),
            subjectPrefix = binding.etSubjectPrefix.text.toString().trim()
                .ifEmpty { "[Sticky Note]" },
            ocrLanguageTag = binding.etOcrLanguage.text.toString().trim().ifEmpty { "en-US" },
            stylusOnlyDefault = binding.cbStylusOnlyDefault.isChecked
        )
    }

    private fun finishWithoutAnimation() {
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }
}
