package com.example.customme

import com.google.firebase.firestore.DocumentId

/** Диалог двух пользователей (коллекция «chats» в Firestore). */
data class Chat(
    @DocumentId val id: String = "",
    /** uid обоих участников — по этому полю ищем чаты пользователя. */
    val participants: List<String> = emptyList(),
    /** uid → имя участника (для отображения без лишних запросов). */
    val participantNames: Map<String, String> = emptyMap(),
    val lastMessage: String = "",
    val lastMessageAt: Long = 0L,
    val createdAt: Long = 0L
)
