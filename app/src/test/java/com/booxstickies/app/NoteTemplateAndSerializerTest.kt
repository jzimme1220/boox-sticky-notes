package com.booxstickies.app

import com.booxstickies.app.data.NoteJsonSerializer
import com.booxstickies.app.model.ExportStatus
import com.booxstickies.app.model.InkPoint
import com.booxstickies.app.model.InkStroke
import com.booxstickies.app.model.NoteTemplates
import com.booxstickies.app.model.StickyNote
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteTemplateAndSerializerTest {

    @Test
    fun defaultTemplateHasExpectedThreeFields() {
        val template = NoteTemplates.defaultTemplate()
        assertEquals("customer_task_v1", template.id)
        assertEquals(3, template.fields.size)
        assertEquals(
            listOf("customer", "task", "details"),
            template.fields.map { it.id }
        )
        assertEquals(1.0f, template.totalWeight, 0.0001f)
    }

    @Test
    fun stickyNoteJsonRoundTripPreservesStrokesAndOcr() {
        val original = StickyNote(
            id = "note-1234",
            templateId = NoteTemplates.CUSTOMER_TASK_V1.id,
            createdAtMs = 1700000000000L,
            updatedAtMs = 1700000005000L,
            strokesByField = mapOf(
                NoteTemplates.FIELD_CUSTOMER to listOf(
                    InkStroke(
                        id = "stroke-1",
                        fieldId = NoteTemplates.FIELD_CUSTOMER,
                        points = listOf(
                            InkPoint(0.1f, 0.2f, 100L, 0.8f),
                            InkPoint(0.5f, 0.6f, 110L, 1.0f)
                        ),
                        baseWidthRatio = 0.0035f
                    )
                )
            ),
            ocrTextByField = mapOf(
                NoteTemplates.FIELD_CUSTOMER to "Acme Corp",
                NoteTemplates.FIELD_TASK to "Send revised quote",
                NoteTemplates.FIELD_DETAILS to "Due Friday 3pm"
            ),
            renderedImagePath = "/data/user/0/com.booxstickies.app/files/notes/note-1234/note.png",
            exportStatus = ExportStatus.SENT,
            exportedAtMs = 1700000010000L
        )

        val json = NoteJsonSerializer.toJson(original)
        val restored = NoteJsonSerializer.fromJson(json)

        assertEquals(original.id, restored.id)
        assertEquals(original.templateId, restored.templateId)
        assertEquals(original.exportStatus, restored.exportStatus)
        assertEquals(original.ocrTextByField, restored.ocrTextByField)
        assertEquals(original.renderedImagePath, restored.renderedImagePath)
        assertEquals(original.exportedAtMs, restored.exportedAtMs)
        assertTrue(restored.hasAnyInk())

        val restoredStroke = restored.strokesByField[NoteTemplates.FIELD_CUSTOMER]?.first()
        assertEquals(2, restoredStroke?.points?.size)
        assertEquals(0.1f, restoredStroke!!.points[0].x, 0.0001f)
        assertEquals(110L, restoredStroke.points[1].timestampMs)
    }
}
