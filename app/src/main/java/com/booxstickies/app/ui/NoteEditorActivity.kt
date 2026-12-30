package com.booxstickies.app.ui

import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.booxstickies.app.BooxStickiesApp
import com.booxstickies.app.R
import com.booxstickies.app.canvas.NoteImageRenderer
import com.booxstickies.app.canvas.StructuredInkCanvasView
import com.booxstickies.app.databinding.ActivityNoteEditorBinding
import com.booxstickies.app.model.NoteTemplates
import com.booxstickies.app.model.StickyNote
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Full-screen structured handwriting canvas with a single-tap "DONE" export trigger.
 */
class NoteEditorActivity : AppCompatActivity() {

    private lateinit var binding: ActivityNoteEditorBinding

    private val app: BooxStickiesApp
        get() = application as BooxStickiesApp

    private var currentNote: StickyNote = StickyNote(
        templateId = NoteTemplates.defaultTemplate().id
    )
    private var isProcessingDone = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityNoteEditorBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val settings = app.settingsStore.load()
        binding.inkCanvas.stylusOnly = settings.stylusOnlyDefault
        updateStylusOnlyButton()
        updateToolButtons()

        setupToolbar()
        loadInitialNote()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (!isProcessingDone) {
                    saveDraftAndClose()
                }
            }
        })
    }

    override fun onResume() {
        super.onResume()
        binding.inkCanvas.setHardwareRawDrawingPaused(false)
    }

    override fun onPause() {
        binding.inkCanvas.setHardwareRawDrawingPaused(true)
        super.onPause()
    }

    private fun loadInitialNote() {
        val existingId = intent.getStringExtra(EXTRA_NOTE_ID)
        if (existingId.isNullOrBlank()) {
            binding.inkCanvas.template = currentNote.template()
            return
        }

        lifecycleScope.launch {
            val loaded = app.noteRepository.getNoteById(existingId)
            if (loaded != null) {
                currentNote = loaded
                binding.inkCanvas.template = loaded.template()
                binding.inkCanvas.loadStrokes(loaded.strokesByField)
            } else {
                binding.inkCanvas.template = currentNote.template()
            }
        }
    }

    private fun setupToolbar() {
        binding.btnBack.setOnClickListener {
            if (!isProcessingDone) saveDraftAndClose()
        }

        binding.btnPen.setOnClickListener {
            binding.inkCanvas.toolMode = StructuredInkCanvasView.ToolMode.PEN
            updateToolButtons()
        }

        binding.btnEraser.setOnClickListener {
            binding.inkCanvas.toolMode = StructuredInkCanvasView.ToolMode.ERASER
            updateToolButtons()
        }

        binding.btnUndo.setOnClickListener {
            binding.inkCanvas.undoLastAction()
        }

        binding.btnClear.setOnClickListener {
            binding.inkCanvas.clearAll()
        }

        binding.btnStylusOnly.setOnClickListener {
            binding.inkCanvas.stylusOnly = !binding.inkCanvas.stylusOnly
            updateStylusOnlyButton()
        }

        // Single-tap DONE workflow: zero menus, immediately renders PNG -> OCR -> queues email
        binding.btnDone.setOnClickListener {
            if (!isProcessingDone) {
                triggerOneClickDone()
            }
        }
    }

    private fun triggerOneClickDone() {
        if (!binding.inkCanvas.hasAnyInk()) {
            Toast.makeText(this, "Write something before tapping DONE.", Toast.LENGTH_SHORT).show()
            return
        }

        isProcessingDone = true
        setUiBusy(true, "Exporting PNG, running OCR & queueing email...")

        val updatedNote = currentNote.copy(
            strokesByField = binding.inkCanvas.exportStrokesByField(),
            updatedAtMs = System.currentTimeMillis()
        )
        currentNote = updatedNote

        lifecycleScope.launch {
            try {
                val outcome = app.processingPipeline.processAndQueueExport(updatedNote)
                currentNote = outcome.note
                Toast.makeText(this@NoteEditorActivity, outcome.statusMessage, Toast.LENGTH_LONG)
                    .show()
                finishWithoutAnimation()
            } catch (ex: Exception) {
                isProcessingDone = false
                setUiBusy(false, null)
                Toast.makeText(
                    this@NoteEditorActivity,
                    "Export failed: ${ex.localizedMessage ?: "Unknown error"}",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun saveDraftAndClose() {
        val strokes = binding.inkCanvas.exportStrokesByField()
        if (strokes.isEmpty() && intent.getStringExtra(EXTRA_NOTE_ID).isNullOrBlank()) {
            finishWithoutAnimation()
            return
        }

        isProcessingDone = true
        val draftNote = currentNote.copy(
            strokesByField = strokes,
            updatedAtMs = System.currentTimeMillis()
        )
        lifecycleScope.launch {
            withContext(Dispatchers.IO) {
                val pngFile = app.noteRepository.imageFileForNote(draftNote.id)
                NoteImageRenderer.renderToPng(draftNote, pngFile)
                app.noteRepository.saveNote(
                    draftNote.copy(renderedImagePath = pngFile.absolutePath)
                )
            }
            finishWithoutAnimation()
        }
    }

    private fun setUiBusy(busy: Boolean, statusText: String?) {
        binding.inkCanvas.setHardwareRawDrawingPaused(busy)
        binding.btnDone.isEnabled = !busy
        binding.btnBack.isEnabled = !busy
        binding.btnPen.isEnabled = !busy
        binding.btnEraser.isEnabled = !busy
        binding.btnUndo.isEnabled = !busy
        binding.btnClear.isEnabled = !busy
        binding.btnStylusOnly.isEnabled = !busy
        if (busy && !statusText.isNullOrBlank()) {
            binding.tvProcessingStatus.visibility = View.VISIBLE
            binding.tvProcessingStatus.text = statusText
        } else {
            binding.tvProcessingStatus.visibility = View.GONE
        }
    }

    private fun updateToolButtons() {
        val isPen = binding.inkCanvas.toolMode == StructuredInkCanvasView.ToolMode.PEN
        styleToggle(binding.btnPen, selected = isPen)
        styleToggle(binding.btnEraser, selected = !isPen)
    }

    private fun updateStylusOnlyButton() {
        styleToggle(binding.btnStylusOnly, selected = binding.inkCanvas.stylusOnly)
    }

    private fun styleToggle(view: android.widget.TextView, selected: Boolean) {
        if (selected) {
            view.setBackgroundResource(R.drawable.bg_eink_button_solid)
            view.setTextColor(ContextCompat.getColor(this, R.color.eink_white))
        } else {
            view.setBackgroundResource(R.drawable.bg_eink_button_outline)
            view.setTextColor(ContextCompat.getColor(this, R.color.eink_black))
        }
    }

    private fun finishWithoutAnimation() {
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    companion object {
        const val EXTRA_NOTE_ID = "extra_note_id"
    }
}
