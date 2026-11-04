package com.example.customme

import com.google.firebase.firestore.DocumentId

/** Сообщение внутри чата (подколлекция «messages» документа чата). */
data class Message(
    @DocumentId val id: String = "",
    val senderId: String = "",
    val text: String = "",
    val createdAt: Long = 0L
)
