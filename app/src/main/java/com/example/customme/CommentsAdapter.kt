package com.example.customme

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.example.customme.databinding.ItemCommentBinding

/** Список комментариев под публикацией: автор, время, текст. */
class CommentsAdapter : RecyclerView.Adapter<CommentsAdapter.CommentViewHolder>() {

    private var comments: List<Comment> = emptyList()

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

        with(holder.binding) {
            tvCommentAuthor.text = comment.authorName
                .takeIf { it.isNotBlank() }
                ?: "пользователь"
            tvCommentTime.text = TimeFormat.commentTime(comment.createdAt)
            tvCommentText.text = comment.text
        }
    }
}
