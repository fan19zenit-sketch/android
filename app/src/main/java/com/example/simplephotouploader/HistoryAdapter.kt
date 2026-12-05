package com.example.simplephotouploader

import android.graphics.BitmapFactory
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.DiffUtil
import java.io.File

internal class HistoryAdapter(
    private val onDeleteFromChat: (PhotoHistoryStore.Entry) -> Unit,
    private val onOpenPhoto: (PhotoHistoryStore.Entry) -> Unit,
    private val onRetry: (PhotoHistoryStore.Entry) -> Unit,
    private val onOpenReport: (HistoryRow) -> Unit,
    private val onRetryReport: (HistoryRow) -> Unit,
) : ListAdapter<HistoryRow, HistoryAdapter.ViewHolder>(object : DiffUtil.ItemCallback<HistoryRow>() {
    override fun areItemsTheSame(a: HistoryRow, b: HistoryRow) = a.id == b.id
    override fun areContentsTheSame(a: HistoryRow, b: HistoryRow) = a == b
}) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_history_entry, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val row = getItem(position)
        holder.bind(row.latest, onDeleteFromChat, onOpenPhoto, onRetry)
        if (row.reportMode != null) holder.bindReport(row, onOpenReport, onRetryReport)
    }

    class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val thumbnail = itemView.findViewById<ImageView>(R.id.ivThumb)
        private val title = itemView.findViewById<TextView>(R.id.tvHistoryTitle)
        private val subtitle = itemView.findViewById<TextView>(R.id.tvHistorySubtitle)
        private val status = itemView.findViewById<TextView>(R.id.tvHistoryStatus)
        private val deleteButton = itemView.findViewById<Button>(R.id.btnDeleteFromChat)
        private val retryButton = itemView.findViewById<Button>(R.id.btnRetry)

        fun bind(
            item: PhotoHistoryStore.Entry,
            onDeleteFromChat: (PhotoHistoryStore.Entry) -> Unit,
            onOpenPhoto: (PhotoHistoryStore.Entry) -> Unit,
            onRetry: (PhotoHistoryStore.Entry) -> Unit,
        ) {
            title.text = itemView.context.getString(
                R.string.history_item_time,
                PhotoHistoryStore.formatTimestamp(item.capturedAt) ?: "--:--"
            )

            val sentAt = PhotoHistoryStore.formatTimestamp(item.sentAt)
            subtitle.text = when {
                item.chatDeleted -> itemView.context.getString(R.string.history_deleted_from_chat)
                item.status == "sent" -> if (sentAt != null) {
                    itemView.context.getString(R.string.history_sent_at, sentAt)
                } else {
                    itemView.context.getString(R.string.history_status_sent)
                }
                item.status == "uploaded_to_server" -> itemView.context.getString(R.string.history_status_server)
                item.status == "sending_to_chat" -> itemView.context.getString(R.string.history_status_chat)
                item.status == "sending" -> itemView.context.getString(R.string.history_status_sending)
                item.status == "retrying" -> listOfNotNull(
                    itemView.context.getString(R.string.history_status_retrying), item.error).joinToString("\n")
                item.error != null -> item.error
                else -> itemView.context.getString(R.string.history_waiting)
            }
            if (item.photoContextAck == "conflict") {
                subtitle.text = "${subtitle.text}\n${itemView.context.getString(R.string.history_cook_context_conflict)}"
            }
            if (item.photoContextAck == "invalid_context") {
                subtitle.text = "${subtitle.text}\n${itemView.context.getString(R.string.history_cook_context_invalid)}"
            }

            if (BuildConfig.FLAVOR == "clean") {
                title.text = item.reportTitle ?: item.captureAuthor ?: "Фото"
                subtitle.text = listOfNotNull(PhotoHistoryStore.formatTimestamp(item.capturedAt),
                    item.error?.takeIf { item.status in setOf("retrying", "error", "needs_review", "delivery_unknown") },
                    when (item.photoContextAck) {
                        "conflict" -> itemView.context.getString(R.string.history_cook_context_conflict)
                        "invalid_context" -> itemView.context.getString(R.string.history_cook_context_invalid)
                        else -> null
                    }).joinToString("\n")
                val delivered = item.status == "sent" && !item.chatDeleted
                status.backgroundTintList = android.content.res.ColorStateList.valueOf(
                    itemView.context.getColor(if (delivered) R.color.photo_success_surface else R.color.photo_tile))
            }
            status.text = if (BuildConfig.FLAVOR == "clean") {
                itemView.context.getString(HistoryDisplay.status(item.status, item.chatDeleted))
            } else when (item.status) {
                "sent" -> if (item.chatDeleted) {
                    itemView.context.getString(R.string.history_status_deleted)
                } else {
                    itemView.context.getString(R.string.history_status_sent)
                }
                "queued" -> itemView.context.getString(R.string.history_status_queued)
                "sending" -> itemView.context.getString(R.string.history_status_sending)
                "uploaded_to_server" -> itemView.context.getString(R.string.history_status_server)
                "sending_to_chat" -> itemView.context.getString(R.string.history_status_chat)
                "retrying" -> itemView.context.getString(R.string.history_status_retrying)
                "error" -> itemView.context.getString(R.string.history_status_error)
                "needs_review" -> itemView.context.getString(R.string.history_needs_review)
                "delivery_unknown" -> itemView.context.getString(R.string.history_needs_review)
                else -> item.status
            }

            val thumbFile = item.thumbnailPath?.let(::File)
            if (thumbFile != null && thumbFile.exists()) {
                val bitmap = BitmapFactory.decodeFile(thumbFile.absolutePath)
                thumbnail.setImageBitmap(bitmap)
            } else {
                thumbnail.setImageResource(android.R.drawable.ic_menu_report_image)
            }

            // A purchase message can contain the receipt and several purchase photographs.
            val canDeleteFromChat = item.canDeleteInChat()
            deleteButton.visibility = if (canDeleteFromChat) View.VISIBLE else View.GONE
            deleteButton.setOnClickListener {
                onDeleteFromChat(item)
            }
            retryButton?.visibility = if (item.photoContextAck == "invalid_context" || item.canRetryLocal())
                View.VISIBLE else View.GONE
            retryButton?.setOnClickListener { onRetry(item) }
            itemView.findViewById<View>(R.id.rowActions)?.let { anchor ->
                val retry = retryButton?.visibility == View.VISIBLE
                anchor.visibility = if (canDeleteFromChat || retry) View.VISIBLE else View.GONE
                anchor.setOnClickListener {
                    val labels = listOfNotNull(R.string.history_retry.takeIf { retry },
                        R.string.history_delete_chat.takeIf { canDeleteFromChat })
                    val context = it.context
                    context.showPhotoChoices("Действия со снимком", labels.map(context::getString)) { index ->
                        if (labels[index] == R.string.history_retry) onRetry(item) else onDeleteFromChat(item)
                    }
                }
            }
            status.setTextColor(if (BuildConfig.FLAVOR == "clean") itemView.context.getColor(when {
                item.status == "sent" && !item.chatDeleted -> R.color.photo_success_text
                item.status in setOf("error", "needs_review", "delivery_unknown") -> R.color.sushi_rose
                else -> R.color.photo_muted
            }) else android.graphics.Color.parseColor(when {
                item.status == "sent" && !item.chatDeleted -> "#25745B"
                item.status in setOf("error", "needs_review", "delivery_unknown") -> "#B33C4A"
                else -> "#765725"
            }))
            itemView.setOnClickListener {
                onOpenPhoto(item)
            }
        }

        fun bindReport(row: HistoryRow, onOpen: (HistoryRow) -> Unit, onRetry: (HistoryRow) -> Unit) {
            val context = itemView.context
            title.text = checkNotNull(row.reportMode).label
            val delivered = row.deliveredCount
            val complete = delivered == row.photos.size
            val details = listOfNotNull(
                PhotoHistoryStore.formatTimestamp(row.latest.capturedAt),
                context.getString(R.string.history_report_draft).takeIf { row.hasDraft },
                context.getString(R.string.history_report_deleted).takeIf { row.hasDeleted },
            )
            subtitle.text = details.joinToString("  ·  ")
            status.text = listOfNotNull(
                context.getString(R.string.history_report_progress, delivered, row.photos.size),
                R.string.history_report_unknown.takeIf { row.hasUnconfirmed }?.let(context::getString),
                R.string.history_status_error.takeIf { row.hasError }?.let(context::getString),
            ).joinToString("\n")
            status.backgroundTintList = android.content.res.ColorStateList.valueOf(
                context.getColor(if (complete) R.color.photo_success_surface else R.color.photo_tile))
            status.setTextColor(context.getColor(when {
                row.hasError || row.hasUnconfirmed -> R.color.sushi_rose
                complete -> R.color.photo_success_text
                else -> R.color.photo_muted
            }))
            deleteButton.visibility = View.GONE
            val retry = row.photos.any { it.canRetryLocal() }
            retryButton?.visibility = if (retry) View.VISIBLE else View.GONE
            retryButton?.setOnClickListener { onRetry(row) }
            itemView.findViewById<View>(R.id.rowActions)?.apply {
                visibility = if (retry) View.VISIBLE else View.GONE
                setOnClickListener { onRetry(row) }
            }
            itemView.setOnClickListener { onOpen(row) }
        }
    }
}
