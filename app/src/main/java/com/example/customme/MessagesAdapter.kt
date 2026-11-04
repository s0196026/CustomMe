package com.example.customme

import android.graphics.Color
import android.view.Gravity
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.example.customme.databinding.ItemMessageBinding

/** Сообщения чата: свои — справа (зелёные), чужие — слева (серые). */
class MessagesAdapter(
    private val currentUid: String
) : RecyclerView.Adapter<MessagesAdapter.MessageViewHolder>() {

    private var messages: List<Message> = emptyList()

    fun submitList(newMessages: List<Message>) {
        messages = newMessages
        notifyDataSetChanged()
    }

    inner class MessageViewHolder(val binding: ItemMessageBinding) :
        RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): MessageViewHolder {
        val binding = ItemMessageBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return MessageViewHolder(binding)
    }

    override fun getItemCount(): Int = messages.size

    override fun onBindViewHolder(holder: MessageViewHolder, position: Int) {
        val message = messages[position]
        val isOwn = message.senderId == currentUid

        with(holder.binding) {
            messageRow.gravity = if (isOwn) Gravity.END else Gravity.START

            bubble.setBackgroundResource(
                if (isOwn) R.drawable.bg_message_out else R.drawable.bg_message_in
            )

            tvMessage.text = message.text
            tvMessage.setTextColor(
                if (isOwn) Color.WHITE else Color.parseColor("#222222")
            )

            tvTime.text = TimeFormat.messageTime(message.createdAt)
            tvTime.setTextColor(
                if (isOwn) Color.parseColor("#CCFFFFFF") else Color.parseColor("#8A8A8A")
            )
        }
    }
}
