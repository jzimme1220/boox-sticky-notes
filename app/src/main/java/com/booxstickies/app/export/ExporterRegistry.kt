package com.booxstickies.app.export

import com.booxstickies.app.data.SettingsStore

/**
 * Central registry resolving the active [NoteExporter].
 *
 * V1 registers only [EmailExporter]. Future exporters (such as a Notion API exporter)
 * can be registered here without modifying callers.
 */
class ExporterRegistry(settingsStore: SettingsStore) {

    val emailExporter: EmailExporter = EmailExporter(settingsStore)

    private val providers: Map<String, NoteExporter> = mapOf(
        emailExporter.id to emailExporter
    )

    fun activeExporter(): NoteExporter = emailExporter

    fun byId(exporterId: String): NoteExporter = providers[exporterId] ?: emailExporter
}
