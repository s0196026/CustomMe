package com.example.customme

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.example.customme.databinding.ItemChatBinding

/** Список чатов: аватар с первой буквой имени, имя, последнее сообщение, время. */
class ChatsAdapter(
    private val currentUid: String,
    private val onChatClick: (Chat) -> Unit
) : RecyclerView.Adapter<ChatsAdapter.ChatViewHolder>() {

    private var chats: List<Chat> = emptyList()

    fun submitList(newChats: List<Chat>) {
        chats = newChats
        notifyDataSetChanged()
    }

    /** Имя собеседника: второй участник чата (не текущий пользователь). */
    private fun otherName(chat: Chat): String {
        return chat.participantNames.entries
            .firstOrNull { (uid, _) -> uid != currentUid }
            ?.value
            ?.takeIf { it.isNotBlank() }
            ?: "пользователь"
    }

    inner class ChatViewHolder(val binding: ItemChatBinding) :
        RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ChatViewHolder {
        val binding = ItemChatBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return ChatViewHolder(binding)
    }

    override fun getItemCount(): Int = chats.size

    override fun onBindViewHolder(holder: ChatViewHolder, position: Int) {
        val chat = chats[position]
        val name = otherName(chat)

        with(holder.binding) {
            tvChatName.text = name
            tvChatLetter.text = name.trim()
                .firstOrNull()
                ?.uppercaseChar()
                ?.toString()
                ?: "?"

            tvLastMessage.text = chat.lastMessage.ifBlank { "начните переписку" }
            tvTime.text = TimeFormat.chatTime(chat.lastMessageAt)

            root.setOnClickListener { onChatClick(chat) }
        }
    }
}
