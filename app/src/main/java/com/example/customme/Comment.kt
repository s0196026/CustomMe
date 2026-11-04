package com.example.customme

import com.google.firebase.firestore.DocumentId

/** Комментарий под публикацией (подколлекция «comments» документа поста). */
data class Comment(
    @DocumentId val id: String = "",
    val authorId: String = "",
    val authorName: String = "",
    val text: String = "",
    val createdAt: Long = 0L
)
