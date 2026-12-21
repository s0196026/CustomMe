package com.example.customme

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.tasks.await

/**
 * Уведомления экрана «Уведомления»: чужие комментарии к моим публикациям.
 *
 * Отдельная коллекция `notifications` не ведётся — список вычисляется
 * на лету из моих постов и их подколлекций «comments». Плюсы: комментарии,
 * оставленные до появления раздела, тоже попадают в уведомления, а запись
 * при каждом ответе не нужна. Минус: при каждом открытии экрана читаются
 * комментарии моих постов.
 */
object NotificationRepository {

    /** Сколько последних комментариев смотрим на одну публикацию. */
    private const val COMMENTS_PER_POST = 30L

    /** Максимум уведомлений на экране (свежие сверху). */
    private const val MAX_NOTIFICATIONS = 50

    private val firestore by lazy { FirebaseFirestore.getInstance() }

    private val currentUid: String?
        get() = FirebaseAuth.getInstance().currentUser?.uid

    private fun comments(postId: String) = firestore
        .collection("posts")
        .document(postId)
        .collection("comments")

    /** Одноразовая загрузка: мои посты → их комментарии → уведомления. */
    suspend fun loadCommentNotifications(): List<NotificationItem> {
        val uid = currentUid ?: error("Пользователь не авторизован")

        val posts = firestore.collection("posts")
            .whereEqualTo("authorId", uid)
            .get()
            .await()
            .documents
            .mapNotNull { document -> document.toObject(Post::class.java) }

        return coroutineScope {
            // Комментарии разных постов читаем паралленно.
            posts.map { post ->
                async { loadNotificationsForPost(uid, post) }
            }
                .awaitAll()
                .flatten()
                .sortedByDescending { item -> item.createdAt }
                .take(MAX_NOTIFICATIONS)
        }
    }

    private suspend fun loadNotificationsForPost(
        uid: String,
        post: Post
    ): List<NotificationItem> {
        val comments = comments(post.id)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(COMMENTS_PER_POST)
            .get()
            .await()
            .documents
            .mapNotNull { document -> document.toObject(Comment::class.java) }

        return comments
            // Свой собственный комментарий — не повод для уведомления.
            .filter { comment -> comment.authorId != uid }
            .map { comment ->
                NotificationItem(
                    commentId = comment.id,
                    postId = post.id,
                    postTitle = post.title,
                    authorId = comment.authorId,
                    authorName = comment.authorName,
                    text = comment.text,
                    createdAt = comment.createdAt
                )
            }
    }
}
