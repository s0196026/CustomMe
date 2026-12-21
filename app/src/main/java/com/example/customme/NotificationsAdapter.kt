package com.example.customme

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.example.customme.databinding.ItemNotificationBinding

/**
 * Список уведомлений: автор комментария, время, публикация
 * и текст комментария (одна строка). Нажатие открывает публикацию.
 */
class NotificationsAdapter(
    /** Нажатие на уведомление — открытие публикации с комментарием. */
    private val onItemClick: (NotificationItem) -> Unit
) : RecyclerView.Adapter<NotificationsAdapter.NotificationViewHolder>() {

    private var items: List<NotificationItem> = emptyList()

    fun submitList(newItems: List<NotificationItem>) {
        items = newItems
        notifyDataSetChanged()
    }

    inner class NotificationViewHolder(val binding: ItemNotificationBinding) :
        RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): NotificationViewHolder {
        val binding = ItemNotificationBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return NotificationViewHolder(binding)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: NotificationViewHolder, position: Int) {
        val item = items[position]

        with(holder.binding) {
            tvNotificationAuthor.text = item.authorName
                .takeIf { it.isNotBlank() }
                ?: "пользователь"
            tvNotificationTime.text = TimeFormat.commentTime(item.createdAt)

            // «к публикации «Название»» — так понятно, на что отвечали.
            tvNotificationPost.text = if (item.postTitle.isNotBlank()) {
                "к публикации «${item.postTitle}»"
            } else {
                "к публикации"
            }

            // Текст комментария — максимум одна строка (см. item_notification.xml).
            tvNotificationText.text = item.text

            root.setOnClickListener { onItemClick(item) }
        }
    }
}
