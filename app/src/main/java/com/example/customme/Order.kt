package com.example.customme

import com.google.firebase.firestore.DocumentId

/** Позиция заказа — снимок объявления на момент покупки. */
data class OrderItem(
    val postId: String = "",
    val title: String = "",
    val price: Double? = null,
    val coverUrl: String = ""
)

/**
 * Заказ в коллекции `orders` — оформляется из корзины.
 *
 * Один документ — один продавец: выбранные в корзине объявления
 * группируются по автору, поэтому в «покупках» и «заказах» каждый
 * продавец видит свою часть.
 */
data class Order(
    @DocumentId val id: String = "",
    /** Кто купил. */
    val buyerId: String = "",
    val buyerName: String = "",
    /** У кого купили (authorId объявления). */
    val sellerId: String = "",
    val sellerName: String = "",
    /** Товары заказа — снимок на момент покупки. */
    val items: List<OrderItem> = emptyList(),
    /** Адрес пункта выдачи, указанный при оформлении. */
    val pickupPoint: String = "",
    val totalPrice: Double = 0.0,
    val createdAt: Long = 0L
) {
    /** Сумма одной строкой: «1 500 ₽». */
    val totalPriceLabel: String
        get() = Post.formatPrice(totalPrice)

    /** Товары одной строкой через перенос: «джинсы — 1 500 ₽». */
    val itemsLabel: String
        get() = items.joinToString("\n") { item ->
            val price = item.price?.let { value -> Post.formatPrice(value) }
            if (price == null) item.title else "${item.title} — $price"
        }
}
