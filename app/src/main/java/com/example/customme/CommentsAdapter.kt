package com.example.customme

import android.graphics.Color
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.example.customme.databinding.ItemCommentBinding

/** Список комментариев под публикацией: автор, время, текст. */
class CommentsAdapter(
    /** Нажатие на имя автора — переход на его профиль. */
    private val onAuthorClick: (Comment) -> Unit = {}
) : RecyclerView.Adapter<CommentsAdapter.CommentViewHolder>() {

    private var comments: List<Comment> = emptyList()

    /**
     * Комментарий, на который прокрутили из уведомления, — подсвечивается
     * фоном. Хранится здесь, чтобы выделение переживало перерисовку списка.
     */
    var highlightedId: String? = null
        set(value) {
            if (field == value) return
            field = value
            notifyDataSetChanged()
        }

    fun submitList(newComments: List<Comment>) {
        comments = newComments
        notifyDataSetChanged()
    }

    inner class CommentViewHolder(val binding: ItemCommentBinding) :
        RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): CommentViewHolder {
        val binding = ItemCommentBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return CommentViewHolder(binding)
    }

    override fun getItemCount(): Int = comments.size

    override fun onBindViewHolder(holder: CommentViewHolder, position: Int) {
        val comment = comments[position]

        // Якорь из уведомления — светло-зелёный фон, остальные — без заливки.
        holder.itemView.setBackgroundColor(
            if (comment.id == highlightedId) HIGHLIGHT_COLOR else Color.TRANSPARENT
        )

        with(holder.binding) {
            tvCommentAuthor.text = comment.authorName
                .takeIf { it.isNotBlank() }
                ?: "пользователь"
            tvCommentTime.text = TimeFormat.commentTime(comment.createdAt)
            tvCommentText.text = comment.text

            // Имя автора подсвечено как ссылка: открываем его профиль.
            tvCommentAuthor.setOnClickListener { onAuthorClick(comment) }
        }
    }

    private companion object {
        /** Светло-зелёная заливка комментария, на который пришли из уведомления. */
        const val HIGHLIGHT_COLOR = 0xFFE8F5E9.toInt()
    }
}
