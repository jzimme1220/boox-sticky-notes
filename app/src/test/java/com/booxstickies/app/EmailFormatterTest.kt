package com.booxstickies.app

import com.booxstickies.app.export.EmailMessageFormatter
import com.booxstickies.app.model.NoteField
import com.booxstickies.app.model.NoteTemplate
import com.booxstickies.app.model.NoteTemplates
import com.booxstickies.app.model.StickyNote
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EmailFormatterTest {

    @Test
    fun buildsSubjectAndLabeledBodyForCustomerTaskTemplate() {
        val template = NoteTemplates.CUSTOMER_TASK_V1
        val note = StickyNote(id = "abc12345", updatedAtMs = 1700000000000L)
        val fields = mapOf(
            NoteTemplates.FIELD_CUSTOMER to "Northwind Traders",
            NoteTemplates.FIELD_TASK to "Follow up on renewal",
            NoteTemplates.FIELD_DETAILS to "Call Sarah before Thursday 2pm"
        )

        val subject = EmailMessageFormatter.buildSubject("[Sticky Note]", note, template, fields)
        val body = EmailMessageFormatter.buildBody(note, template, fields)

        assertEquals("[Sticky Note] Northwind Traders — Follow up on renewal", subject)
        assertTrue(body.contains("CUSTOMER:\nNorthwind Traders"))
        assertTrue(body.contains("TASK:\nFollow up on renewal"))
        assertTrue(body.contains("DETAILS / NOTES:\nCall Sarah before Thursday 2pm"))
    }

    @Test
    fun dynamicallySupportsFutureCustomTemplatesWithoutCodeChanges() {
        val thoughtsTemplate = NoteTemplate(
            id = "thoughts_v1",
            name = "Quick Thought",
            fields = listOf(
                NoteField(id = "thought", label = "THOUGHT", weight = 1.0f, multiline = true)
            )
        )
        val note = StickyNote(id = "thought1", templateId = thoughtsTemplate.id)
        val fields = mapOf("thought" to "Explore Notion API sync for V2")

        val subject = EmailMessageFormatter.buildSubject("[Boox]", note, thoughtsTemplate, fields)
        val body = EmailMessageFormatter.buildBody(note, thoughtsTemplate, fields)

        assertEquals("[Boox] Explore Notion API sync for V2", subject)
        assertTrue(body.contains("THOUGHT:\nExplore Notion API sync for V2"))
    }
}
