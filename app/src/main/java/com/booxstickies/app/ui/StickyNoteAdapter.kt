package com.booxstickies.app.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.booxstickies.app.databinding.ItemStickyNoteBinding
import com.booxstickies.app.model.ExportStatus
import com.booxstickies.app.model.StickyNote
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class StickyNoteAdapter(
    private val scope: CoroutineScope,
    private val onNoteClick: (StickyNote) -> Unit,
    private val onNoteLongClick: (StickyNote) -> Unit
) : ListAdapter<StickyNote, StickyNoteAdapter.NoteViewHolder>(DiffCallback) {

    private val dateFormatter = SimpleDateFormat("MMM d, HH:mm", Locale.US)
    private val thumbnailCache = object : LruCache<String, Bitmap>(16) {}

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): NoteViewHolder {
        val binding = ItemStickyNoteBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return NoteViewHolder(binding)
    }

    override fun onBindViewHolder(holder: NoteViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class NoteViewHolder(
        private val binding: ItemStickyNoteBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        private var boundCacheKey: String? = null

        fun bind(note: StickyNote) {
            binding.tvStatusBadge.text = note.exportStatus.name
            binding.tvTimestamp.text = dateFormatter.format(Date(note.updatedAtMs))
            binding.tvHeadline.text = note.primaryHeadline()

            val subtitle = note.secondarySubtitle()
            if (subtitle.isNotEmpty()) {
                binding.tvSubtitle.visibility = View.VISIBLE
                binding.tvSubtitle.text = subtitle
            } else {
                binding.tvSubtitle.visibility = View.GONE
            }

            if (note.exportStatus == ExportStatus.FAILED && !note.lastExportError.isNullOrBlank()) {
                binding.tvErrorNote.visibility = View.VISIBLE
                binding.tvErrorNote.text = note.lastExportError
            } else {
                binding.tvErrorNote.visibility = View.GONE
            }

            val imagePath = note.renderedImagePath
            val cacheKey = "${note.id}_${note.updatedAtMs}"
            boundCacheKey = cacheKey

            if (imagePath.isNullOrBlank()) {
                binding.ivPreview.setImageDrawable(null)
            } else {
                val cached = thumbnailCache.get(cacheKey)
                if (cached != null && !cached.isRecycled) {
                    binding.ivPreview.setImageBitmap(cached)
                } else {
                    binding.ivPreview.setImageDrawable(null)
                    scope.launch(Dispatchers.IO) {
                        val decoded = decodeSampledThumbnail(imagePath)
                        if (decoded != null) {
                            thumbnailCache.put(cacheKey, decoded)
                            withContext(Dispatchers.Main) {
                                if (boundCacheKey == cacheKey) {
                                    binding.ivPreview.setImageBitmap(decoded)
                                }
                            }
                        }
                    }
                }
            }

            binding.root.setOnClickListener { onNoteClick(note) }
            binding.root.setOnLongClickListener {
                onNoteLongClick(note)
                true
            }
        }
    }

    private fun decodeSampledThumbnail(path: String): Bitmap? {
        val file = File(path)
        if (!file.exists()) return null
        val options = BitmapFactory.Options().apply {
            inSampleSize = 4
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        return runCatching { BitmapFactory.decodeFile(file.absolutePath, options) }.getOrNull()
    }

    private object DiffCallback : DiffUtil.ItemCallback<StickyNote>() {
        override fun areItemsTheSame(oldItem: StickyNote, newItem: StickyNote): Boolean =
            oldItem.id == newItem.id

        override fun areContentsTheSame(oldItem: StickyNote, newItem: StickyNote): Boolean =
            oldItem == newItem
    }
}
