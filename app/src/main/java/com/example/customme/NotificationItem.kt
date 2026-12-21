package com.example.customme

/**
 * Уведомление о чужом комментарии к публикации текущего пользователя.
 *
 * Не хранится в Firestore отдельно — собирается на лету из постов
 * и их подколлекций «comments» (см. [NotificationRepository]).
 */
data class NotificationItem(
    /** id комментария — по нему открываем публикацию с якорем. */
    val commentId: String = "",
    /** id публикации, к которой оставлен комментарий. */
    val postId: String = "",
    /** Название публикации (для строки «к публикации …»). */
    val postTitle: String = "",
    /** Кто написал: uid автора комментария. */
    val authorId: String = "",
    /** Кто написал: имя автора комментария. */
    val authorName: String = "",
    /** Текст комментария. */
    val text: String = "",
    /** Когда написан (мс, System.currentTimeMillis()). */
    val createdAt: Long = 0L
)
