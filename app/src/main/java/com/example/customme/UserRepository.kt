package com.example.customme

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

/**
 * Список заблокированных пользователей текущего аккаунта.
 * Хранится в документе `users/{uid}` в поле `blockedUsers` (map: uid → имя).
 */
object UserRepository {

    private val firestore by lazy { FirebaseFirestore.getInstance() }
    private val users by lazy { firestore.collection("users") }

    private val currentUid: String
        get() = FirebaseAuth.getInstance().currentUser?.uid
            ?: error("Пользователь не авторизован")

    /** Заблокированные пользователи текущего аккаунта, по имени. */
    fun observeBlocked(): Flow<List<BlockedUser>> = callbackFlow {
        val uid = FirebaseAuth.getInstance().currentUser?.uid
        if (uid == null) {
            // Без аккаунта список просто пуст — не роняем потоки, которые его слушают.
            trySend(emptyList())
            close()
            return@callbackFlow
        }

        val listener = users.document(uid).addSnapshotListener { snapshot, error ->
            if (error != null) {
                close(error)
                return@addSnapshotListener
            }

            val raw = snapshot?.get("blockedUsers") as? Map<*, *>

            val result = raw?.entries
                ?.mapNotNull { entry ->
                    val id = entry.key as? String ?: return@mapNotNull null
                    val name = (entry.value as? String)
                        ?.takeIf { it.isNotBlank() }
                        ?: "пользователь"

                    BlockedUser(id, name)
                }
                ?.sortedBy { blocked -> blocked.name.lowercase() }
                ?: emptyList()

            trySend(result)
        }

        awaitClose { listener.remove() }
    }

    /**
     * uid заблокированных — для фильтрации ленты и поиска.
     * Ошибка чтения не должна ронять ленту, поэтому проглатывается:
     * без списка блокировок показываем все публикации.
     */
    fun observeBlockedIds(): Flow<Set<String>> = observeBlocked()
        .map { users -> users.map { blocked -> blocked.uid }.toSet() }
        .catch { emit(emptySet()) }

    /** Блокирует пользователя: записывает его в свой документ `users/{uid}`. */
    suspend fun block(uidToBlock: String, name: String) {
        val uid = currentUid
        require(uidToBlock != uid) { "Нельзя заблокировать самого себя" }

        @Suppress("UNCHECKED_CAST")
        val blocked = users.document(uid).get().await()
            .get("blockedUsers") as? Map<String, String> ?: emptyMap()

        users.document(uid)
            .update("blockedUsers", blocked + (uidToBlock to name))
            .await()
    }

    /** Убирает пользователя из списка заблокированных (в своём документе). */
    suspend fun unblock(uidToRemove: String) {
        val uid = currentUid

        @Suppress("UNCHECKED_CAST")
        val blocked = users.document(uid).get().await()
            .get("blockedUsers") as? Map<String, String> ?: emptyMap()

        if (uidToRemove !in blocked) return

        users.document(uid).update("blockedUsers", blocked - uidToRemove).await()
    }

    /**
     * Есть ли блокировка между текущим пользователем и [otherUid] в любую
     * сторону: я его заблокировал или он меня. Нужно для чатов и комментариев —
     * при взаимной блокировке переписка и ввод закрываются (Д-3).
     */
    suspend fun isBlockedBetween(otherUid: String): Boolean {
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return false
        if (otherUid.isBlank() || otherUid == uid) return false

        @Suppress("UNCHECKED_CAST")
        val mine = users.document(uid).get().await()
            .get("blockedUsers") as? Map<String, String> ?: emptyMap()
        if (otherUid in mine) return true

        @Suppress("UNCHECKED_CAST")
        val theirs = users.document(otherUid).get().await()
            .get("blockedUsers") as? Map<String, String> ?: emptyMap()
        return uid in theirs
    }
}
