package com.booxstickies.app.export

import com.booxstickies.app.model.NoteTemplate
import com.booxstickies.app.model.StickyNote
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Dynamically formats email subject and plain-text body from any [NoteTemplate]
 * and its extracted OCR field values.
 */
object EmailMessageFormatter {

    fun buildSubject(
        subjectPrefix: String,
        note: StickyNote,
        template: NoteTemplate,
        extractedFields: Map<String, String>
    ): String {
        val prefix = subjectPrefix.trim().ifEmpty { "[Sticky Note]" }
        val nonEmptySnippets = template.fields
            .take(2)
            .mapNotNull { field ->
                extractedFields[field.id]
                    ?.replace("\n", " ")
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
                    ?.take(48)
            }

        return if (nonEmptySnippets.isNotEmpty()) {
            "$prefix ${nonEmptySnippets.joinToString(" — ")}"
        } else {
            val formattedDate = SimpleDateFormat("MMM d, HH:mm", Locale.US)
                .format(Date(note.updatedAtMs))
            "$prefix ${template.name} ($formattedDate)"
        }
    }

    fun buildBody(
        note: StickyNote,
        template: NoteTemplate,
        extractedFields: Map<String, String>,
        ocrWarning: String? = null
    ): String {
        val sb = StringBuilder()

        template.fields.forEachIndexed { index, field ->
            val value = extractedFields[field.id]?.trim().orEmpty()
            sb.append(field.label).append(":\n")
            sb.append(value.ifEmpty { "(blank)" }).append("\n")
            if (index != template.fields.lastIndex) {
                sb.append("\n")
            }
        }

        if (!ocrWarning.isNullOrBlank()) {
            sb.append("\nNote: ").append(ocrWarning).append("\n")
        }

        val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
            .format(Date(note.updatedAtMs))
        sb.append("\n---\n")
        sb.append("Template: ").append(template.name).append("\n")
        sb.append("Captured: ").append(timestamp).append("\n")
        sb.append("Original handwritten sticky note is attached as PNG.")

        return sb.toString()
    }
}
