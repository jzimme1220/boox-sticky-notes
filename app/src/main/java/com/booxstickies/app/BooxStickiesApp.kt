package com.booxstickies.app

import android.app.Application
import com.booxstickies.app.data.LocalFileNoteRepository
import com.booxstickies.app.data.NoteRepository
import com.booxstickies.app.data.SettingsStore
import com.booxstickies.app.export.ExporterRegistry
import com.booxstickies.app.export.NoteProcessingPipeline
import com.booxstickies.app.ocr.MlKitDigitalInkOcrEngine
import com.booxstickies.app.ocr.NoteOcrEngine

/**
 * Lightweight Application container providing singletons without annotation-processor overhead.
 */
class BooxStickiesApp : Application() {

    lateinit var settingsStore: SettingsStore
        private set

    lateinit var noteRepository: NoteRepository
        private set

    lateinit var ocrEngine: NoteOcrEngine
        private set

    lateinit var exporterRegistry: ExporterRegistry
        private set

    lateinit var processingPipeline: NoteProcessingPipeline
        private set

    override fun onCreate() {
        super.onCreate()
        settingsStore = SettingsStore(this)
        noteRepository = LocalFileNoteRepository(this)
        ocrEngine = MlKitDigitalInkOcrEngine()
        exporterRegistry = ExporterRegistry(settingsStore)
        processingPipeline = NoteProcessingPipeline(
            appContext = this,
            repository = noteRepository,
            settingsStore = settingsStore,
            ocrEngine = ocrEngine,
            exporterRegistry = exporterRegistry
        )
    }
}
