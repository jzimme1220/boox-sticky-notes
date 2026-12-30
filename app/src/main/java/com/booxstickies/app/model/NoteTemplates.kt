package com.booxstickies.app.model

/**
 * Built-in template registry.
 *
 * V1 uses [CUSTOMER_TASK_V1] exclusively. Additional templates (e.g., a single-box
 * "Thoughts" template) can be registered here in future versions without refactoring
 * the canvas, image renderer, OCR engine, or export providers.
 */
object NoteTemplates {

    const val FIELD_CUSTOMER = "customer"
    const val FIELD_TASK = "task"
    const val FIELD_DETAILS = "details"

    val CUSTOMER_TASK_V1 = NoteTemplate(
        id = "customer_task_v1",
        name = "Customer Task",
        fields = listOf(
            NoteField(
                id = FIELD_CUSTOMER,
                label = "CUSTOMER",
                weight = 0.18f,
                hint = "Client / account name",
                multiline = false,
                showRuledLines = false
            ),
            NoteField(
                id = FIELD_TASK,
                label = "TASK",
                weight = 0.22f,
                hint = "Action item or deliverable",
                multiline = false,
                showRuledLines = false
            ),
            NoteField(
                id = FIELD_DETAILS,
                label = "DETAILS / NOTES",
                weight = 0.60f,
                hint = "Due date, context, follow-ups",
                multiline = true,
                showRuledLines = true
            )
        )
    )

    private val registry: Map<String, NoteTemplate> = mapOf(
        CUSTOMER_TASK_V1.id to CUSTOMER_TASK_V1
    )

    fun defaultTemplate(): NoteTemplate = CUSTOMER_TASK_V1

    fun byId(templateId: String): NoteTemplate = registry[templateId] ?: CUSTOMER_TASK_V1
}
