package com.booxstickies.app.export

import com.booxstickies.app.data.AppSettings
import com.booxstickies.app.data.SettingsStore
import com.booxstickies.app.data.SmtpSecurityMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Date
import java.util.Properties
import javax.activation.DataHandler
import javax.activation.FileDataSource
import javax.mail.AuthenticationFailedException
import javax.mail.Authenticator
import javax.mail.Message
import javax.mail.MessagingException
import javax.mail.PasswordAuthentication
import javax.mail.Session
import javax.mail.Transport
import javax.mail.internet.InternetAddress
import javax.mail.internet.MimeBodyPart
import javax.mail.internet.MimeMessage
import javax.mail.internet.MimeMultipart

/**
 * V1 [NoteExporter] implementation sending both structured OCR text in the email body
 * and the original handwritten PNG as an attachment via SMTP.
 */
class EmailExporter(
    private val settingsStore: SettingsStore
) : NoteExporter {

    override val id: String = "email_smtp_v1"
    override val displayName: String = "Email (SMTP)"

    override fun isConfigured(): Boolean = settingsStore.load().isEmailConfigured()

    override suspend fun export(payload: NoteExportPayload): ExportResult =
        withContext(Dispatchers.IO) {
            val settings = settingsStore.load()
            if (!settings.isEmailConfigured()) {
                return@withContext ExportResult.Failure(
                    message = "Email SMTP settings are incomplete. Open Settings to configure.",
                    isRetryable = false
                )
            }

            if (!payload.renderedImageFile.exists()) {
                return@withContext ExportResult.Failure(
                    message = "Rendered handwritten PNG file is missing.",
                    isRetryable = false
                )
            }

            val subject = EmailMessageFormatter.buildSubject(
                subjectPrefix = settings.subjectPrefix,
                note = payload.note,
                template = payload.template,
                extractedFields = payload.extractedFields
            )
            val body = EmailMessageFormatter.buildBody(
                note = payload.note,
                template = payload.template,
                extractedFields = payload.extractedFields,
                ocrWarning = payload.ocrWarning
            )
            val attachmentName = "sticky-note-${payload.note.id.take(8)}.png"

            sendSmtpEmail(
                settings = settings,
                subject = subject,
                bodyText = body,
                attachmentFile = payload.renderedImageFile,
                attachmentFilename = attachmentName
            )
        }

    suspend fun sendTestEmail(settingsOverride: AppSettings? = null): ExportResult =
        withContext(Dispatchers.IO) {
            val settings = settingsOverride ?: settingsStore.load()
            if (!settings.isEmailConfigured()) {
                return@withContext ExportResult.Failure(
                    message = "Please fill in recipient email, SMTP host, port, username, and password.",
                    isRetryable = false
                )
            }
            sendSmtpEmail(
                settings = settings,
                subject = "${settings.subjectPrefix.trim().ifEmpty { "[Sticky Note]" }} Test Connection",
                bodyText = "Your Boox Sticky Notes SMTP configuration is working.\n\nSent: ${Date()}",
                attachmentFile = null,
                attachmentFilename = null
            )
        }

    private fun sendSmtpEmail(
        settings: AppSettings,
        subject: String,
        bodyText: String,
        attachmentFile: File?,
        attachmentFilename: String?
    ): ExportResult {
        return try {
            val session = createSession(settings)
            val message = MimeMessage(session).apply {
                setFrom(InternetAddress(settings.effectiveSenderEmail()))
                setRecipients(
                    Message.RecipientType.TO,
                    InternetAddress.parse(settings.recipientEmail.trim())
                )
                setSubject(subject, "UTF-8")
                sentDate = Date()
            }

            if (attachmentFile != null) {
                val multipart = MimeMultipart()

                val textPart = MimeBodyPart().apply {
                    setText(bodyText, "UTF-8")
                }
                multipart.addBodyPart(textPart)

                val attachmentPart = MimeBodyPart().apply {
                    dataHandler = DataHandler(FileDataSource(attachmentFile))
                    fileName = attachmentFilename ?: attachmentFile.name
                    disposition = MimeBodyPart.ATTACHMENT
                }
                multipart.addBodyPart(attachmentPart)

                message.setContent(multipart)
            } else {
                message.setText(bodyText, "UTF-8")
            }

            Transport.send(message)
            ExportResult.Success
        } catch (authEx: AuthenticationFailedException) {
            ExportResult.Failure(
                message = "SMTP authentication failed. Check username/app password.",
                isRetryable = false
            )
        } catch (msgEx: MessagingException) {
            ExportResult.Failure(
                message = msgEx.localizedMessage ?: "SMTP delivery error.",
                isRetryable = true
            )
        } catch (ex: Exception) {
            ExportResult.Failure(
                message = ex.localizedMessage ?: "Unexpected export error.",
                isRetryable = true
            )
        }
    }

    private fun createSession(settings: AppSettings): Session {
        val props = Properties().apply {
            put("mail.smtp.auth", "true")
            put("mail.smtp.host", settings.smtpHost.trim())
            put("mail.smtp.port", settings.smtpPort.toString())
            put("mail.smtp.connectiontimeout", "15000")
            put("mail.smtp.timeout", "20000")
            put("mail.smtp.writetimeout", "20000")

            when (settings.smtpSecurityMode) {
                SmtpSecurityMode.STARTTLS -> {
                    put("mail.smtp.starttls.enable", "true")
                    put("mail.smtp.starttls.required", "true")
                }
                SmtpSecurityMode.SSL_TLS -> {
                    put("mail.smtp.ssl.enable", "true")
                    put("mail.smtp.socketFactory.port", settings.smtpPort.toString())
                    put("mail.smtp.socketFactory.class", "javax.net.ssl.SSLSocketFactory")
                }
            }
        }

        return Session.getInstance(
            props,
            object : Authenticator() {
                override fun getPasswordAuthentication(): PasswordAuthentication {
                    return PasswordAuthentication(
                        settings.smtpUsername.trim(),
                        settings.smtpPassword
                    )
                }
            }
        )
    }
}
