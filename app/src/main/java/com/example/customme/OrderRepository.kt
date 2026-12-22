package com.example.customme

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

/**
 * Заказы приложения: коллекция `orders`.
 *
 * Оформление из корзины ([createOrders]) группирует выбранные объявления
 * по продавцам и создаёт по документу на продавца. Два живых списка:
 * [observePurchases] — заказы, которые совершил текущий пользователь,
 * [observeSales] — заказы, сделанные у него (он продавец).
 */
object OrderRepository {

    private val firestore by lazy { FirebaseFirestore.getInstance() }
    private val orders by lazy { firestore.collection("orders") }

    /**
     * Оформляет заказ: по одному документу на каждого продавца среди
     * выбранных объявлений. Корзину не трогает — купленное убирает
     * вызывающий код после успеха.
     */
    suspend fun createOrders(posts: List<Post>, pickupPoint: String) {
        val user = FirebaseAuth.getInstance().currentUser
            ?: error("Пользователь не авторизован")

        val buyerName = user.displayName?.takeIf { it.isNotBlank() } ?: "пользователь"
        val now = System.currentTimeMillis()
        val batch = firestore.batch()

        posts.groupBy { post -> post.authorId }.forEach { (sellerId, sellerPosts) ->
            val items = sellerPosts.map { post ->
                OrderItem(
                    postId = post.id,
                    title = post.title,
                    price = post.price,
                    coverUrl = post.coverUrl.orEmpty()
                )
            }

            batch.set(
                orders.document(),
                mapOf(
                    "buyerId" to user.uid,
                    "buyerName" to buyerName,
                    "sellerId" to sellerId,
                    "sellerName" to sellerPosts.first().authorName,
                    "items" to items,
                    "pickupPoint" to pickupPoint,
                    "totalPrice" to sellerPosts.sumOf { post -> post.price ?: 0.0 },
                    "createdAt" to now
                )
            )
        }

        batch.commit().await()
    }

    /** Заказы, которые совершил текущий пользователь (он покупатель). */
    fun observePurchases(): Flow<List<Order>> = observeByField("buyerId")

    /** Заказы, сделанные у текущего пользователя (он продавец). */
    fun observeSales(): Flow<List<Order>> = observeByField("sellerId")

    /**
     * Живой список заказов по полю, равному uid текущего аккаунта.
     * Равенство по одному полю не требует составного индекса Firestore,
     * сортировка — на стороне клиента.
     */
    private fun observeByField(field: String): Flow<List<Order>> = callbackFlow {
        val uid = FirebaseAuth.getInstance().currentUser?.uid
        if (uid == null) {
            // Без аккаунта список просто пуст — не роняем слушателей.
            trySend(emptyList())
            close()
            return@callbackFlow
        }

        val listener = orders.whereEqualTo(field, uid)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }

                val result = snapshot?.documents
                    ?.mapNotNull { document -> document.toObject(Order::class.java) }
                    ?.sortedByDescending { order -> order.createdAt }
                    ?: emptyList()

                trySend(result)
            }

        awaitClose { listener.remove() }
    }
}
