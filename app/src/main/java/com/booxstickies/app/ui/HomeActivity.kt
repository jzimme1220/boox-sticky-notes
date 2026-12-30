package com.booxstickies.app.ui

import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.GridLayoutManager
import com.booxstickies.app.BooxStickiesApp
import com.booxstickies.app.databinding.ActivityHomeBinding
import com.booxstickies.app.export.EmailMessageFormatter
import com.booxstickies.app.model.StickyNote
import kotlinx.coroutines.launch

/**
 * Main sticky-note board showing saved notes in a clean high-contrast e-ink grid
 * with a prominent one-tap "+ NEW STICKY NOTE" action.
 */
class HomeActivity : AppCompatActivity() {

    private lateinit var binding: ActivityHomeBinding
    private lateinit var adapter: StickyNoteAdapter

    private val app: BooxStickiesApp
        get() = application as BooxStickiesApp

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityHomeBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupGrid()
        setupButtons()
        observeNotes()
    }

    override fun onResume() {
        super.onResume()
        refreshConfigBanner()
        lifecycleScope.launch {
            app.noteRepository.getAllNotes()
        }
    }

    private fun setupGrid() {
        val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val spanCount = if (isLandscape) 3 else 2

        adapter = StickyNoteAdapter(
            scope = lifecycleScope,
            onNoteClick = { note -> openEditor(note.id) },
            onNoteLongClick = { note -> showNoteActionsDialog(note) }
        )

        binding.rvNotes.layoutManager = GridLayoutManager(this, spanCount)
        // Disable RecyclerView animations to avoid e-ink flashing and ghosting
        binding.rvNotes.itemAnimator = null
        binding.rvNotes.adapter = adapter
    }

    private fun setupButtons() {
        binding.btnNewNote.setOnClickListener {
            openEditor(noteId = null)
        }
        binding.btnSettings.setOnClickListener {
            openSettings()
        }
        binding.tvConfigBanner.setOnClickListener {
            openSettings()
        }
    }

    private fun observeNotes() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                app.noteRepository.observeNotes().collect { notes ->
                    adapter.submitList(notes)
                    binding.tvEmptyState.visibility =
                        if (notes.isEmpty()) View.VISIBLE else View.GONE
                }
            }
        }
    }

    private fun refreshConfigBanner() {
        val isConfigured = app.exporterRegistry.activeExporter().isConfigured()
        binding.tvConfigBanner.visibility = if (isConfigured) View.GONE else View.VISIBLE
    }

    private fun openEditor(noteId: String?) {
        val intent = Intent(this, NoteEditorActivity::class.java).apply {
            if (noteId != null) {
                putExtra(NoteEditorActivity.EXTRA_NOTE_ID, noteId)
            }
        }
        startActivity(intent)
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    private fun openSettings() {
        startActivity(Intent(this, SettingsActivity::class.java))
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    private fun showNoteActionsDialog(note: StickyNote) {
        val options = arrayOf(
            "Open / Edit Note",
            "View OCR Text",
            "Resend Email",
            "Delete Note"
        )
        AlertDialog.Builder(this)
            .setTitle(note.primaryHeadline())
            .setItems(options) { _, which ->
                when (which) {
                    0 -> openEditor(note.id)
                    1 -> showOcrPreviewDialog(note)
                    2 -> retrySend(note)
                    3 -> confirmDelete(note)
                }
            }
            .show()
    }

    private fun showOcrPreviewDialog(note: StickyNote) {
        val formatted = EmailMessageFormatter.buildBody(
            note = note,
            template = note.template(),
            extractedFields = note.ocrTextByField,
            ocrWarning = note.lastExportError
        )
        AlertDialog.Builder(this)
            .setTitle("Extracted Text (${note.exportStatus.name})")
            .setMessage(formatted)
            .setPositiveButton("Close", null)
            .show()
    }

    private fun retrySend(note: StickyNote) {
        lifecycleScope.launch {
            val queued = app.processingPipeline.retryExport(note.id)
            val msg = if (queued) {
                "Queued for email delivery"
            } else {
                "Configure SMTP settings first"
            }
            Toast.makeText(this@HomeActivity, msg, Toast.LENGTH_SHORT).show()
        }
    }

    private fun confirmDelete(note: StickyNote) {
        AlertDialog.Builder(this)
            .setTitle("Delete Sticky Note?")
            .setMessage("This removes the handwritten note and its exported PNG from this device.")
            .setPositiveButton("Delete") { _, _ ->
                lifecycleScope.launch {
                    app.noteRepository.deleteNote(note.id)
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
}
