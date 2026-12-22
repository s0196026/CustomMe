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
 * Корзина текущего аккаунта: id объявлений, отмеченных иконкой корзины.
 * Хранятся в документе `users/{uid}` в поле `cart` (массив id объявлений) —
 * по тому же принципу, что и избранное ([FavoritesRepository]).
 */
object CartRepository {

    private val firestore by lazy { FirebaseFirestore.getInstance() }
    private val users by lazy { firestore.collection("users") }

    private val currentUid: String?
        get() = FirebaseAuth.getInstance().currentUser?.uid

    /** Живой список id объявлений в корзине; без аккаунта — пустое множество. */
    fun observeCartIds(): Flow<Set<String>> = callbackFlow {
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

            val raw = snapshot?.get("cart") as? List<*>
            val ids = raw?.filterIsInstance<String>()?.toSet() ?: emptySet()
            trySend(ids)
        }

        awaitClose { listener.remove() }
    }

    /** Кладёт ([inCart] = true) или убирает объявление из корзины. */
    suspend fun setInCart(postId: String, inCart: Boolean) {
        val uid = currentUid ?: error("Пользователь не авторизован")

        val change = if (inCart) {
            FieldValue.arrayUnion(postId)
        } else {
            FieldValue.arrayRemove(postId)
        }

        // merge — документ пользователя мог ещё не существовать (не создаём лишний раз).
        users.document(uid)
            .set(mapOf("cart" to change), SetOptions.merge())
            .await()
    }

    /** Очищает корзину целиком. */
    suspend fun clear() {
        val uid = currentUid ?: error("Пользователь не авторизован")

        users.document(uid)
            .set(mapOf("cart" to emptyList<String>()), SetOptions.merge())
            .await()
    }
}
