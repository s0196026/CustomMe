package com.example.customme

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

/**
 * Комментарии под публикацией: подколлекция «comments» документа поста.
 * Подколлекция, а не общая коллекция — сортировка по createdAt работает
 * без составного индекса.
 */
object CommentRepository {

    private const val MAX_LENGTH = 1000

    private val firestore by lazy { FirebaseFirestore.getInstance() }

    private fun comments(postId: String) = firestore
        .collection("posts")
        .document(postId)
        .collection("comments")

    private val currentUid: String
        get() = FirebaseAuth.getInstance().currentUser?.uid
            ?: error("Пользователь не авторизован")

    /** Комментарии публикации в порядке написания (старые сверху). */
    fun observeComments(postId: String): Flow<List<Comment>> = callbackFlow {
        val listener = comments(postId)
            .orderBy("createdAt", Query.Direction.ASCENDING)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }

                val result = snapshot?.documents
                    ?.mapNotNull { document -> document.toObject(Comment::class.java) }
                    ?: emptyList()

                trySend(result)
            }

        awaitClose { listener.remove() }
    }

    /** Добавляет комментарий текущего пользователя и возвращает его (с id). */
    suspend fun addComment(postId: String, text: String): Comment {
        val trimmed = text.trim()
        require(trimmed.isNotEmpty()) { "Текст комментария пуст" }
        require(trimmed.length <= MAX_LENGTH) { "Комментарий слишком длинный" }

        val user = FirebaseAuth.getInstance().currentUser
            ?: error("Пользователь не авторизован")

        val authorName = user.displayName?.takeIf { it.isNotBlank() }
            ?: user.email?.substringBefore("@")
            ?: "пользователь"

        val now = System.currentTimeMillis()

        val reference = comments(postId).add(
            hashMapOf(
                "authorId" to currentUid,
                "authorName" to authorName,
                "text" to trimmed,
                "createdAt" to now
            )
        ).await()

        return Comment(
            id = reference.id,
            authorId = currentUid,
            authorName = authorName,
            text = trimmed,
            createdAt = now
        )
    }
}
