package com.example.customme

import com.google.firebase.firestore.DocumentId

data class Chat(
    @DocumentId val id: String = "",
    val participants: List<String> = emptyList(),
    val participantNames: Map<String, String> = emptyMap(),
    val lastMessage: String = "",
    val lastMessageAt: Long = 0L,
    val createdAt: Long = 0L
)
