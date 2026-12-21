package com.example.customme

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

/**
 * Избранные публикации текущего аккаунта.
 * Хранятся в документе `users/{uid}` в поле `favorites` (массив id публикаций).
 */
object FavoritesRepository {

    private val firestore by lazy { FirebaseFirestore.getInstance() }
    private val users by lazy { firestore.collection("users") }

    private val currentUid: String?
        get() = FirebaseAuth.getInstance().currentUser?.uid

    /** Живой список id избранных публикаций; без аккаунта — пустое множество. */
    fun observeFavoriteIds(): Flow<Set<String>> = callbackFlow {
        val uid = currentUid
        if (uid == null) {
            trySend(emptySet())
            close()
            return@callbackFlow
        }

        val listener = users.document(uid).addSnapshotListener { snapshot, error ->
            if (error != null) {
                close(error)
                return@addSnapshotListener
            }

            val raw = snapshot?.get("favorites") as? List<*>
            val ids = raw?.filterIsInstance<String>()?.toSet() ?: emptySet()
            trySend(ids)
        }

        awaitClose { listener.remove() }
    }

    /** Добавляет ([favorite] = true) или убирает публикацию из избранного. */
    suspend fun setFavorite(postId: String, favorite: Boolean) {
        val uid = currentUid ?: error("Пользователь не авторизован")

        val change = if (favorite) {
            FieldValue.arrayUnion(postId)
        } else {
            FieldValue.arrayRemove(postId)
        }

        // merge — документ пользователя мог ещё не существовать (не создаём лишний раз).
        users.document(uid)
            .set(mapOf("favorites" to change), SetOptions.merge())
            .await()
    }
}
