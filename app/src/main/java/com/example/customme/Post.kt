package com.example.customme

import com.google.firebase.firestore.DocumentId
import java.text.NumberFormat
import java.util.Locale

data class Post(
    @DocumentId val id: String = "",
    val authorId: String = "",
    val authorName: String = "",
    val title: String = "",
    val description: String = "",
    val tags: List<String> = emptyList(),
    val complexity: String = "",
    val imageUrls: List<String> = emptyList(),
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,

    // --- Объявление о продаже (type = TYPE_LISTING) ---
    // У обычных публикаций полей нет (в Firestore отсутствуют → значения по умолчанию).

    /** Тип документа: [TYPE_POST] — публикация, [TYPE_LISTING] — объявление. */
    val type: String = TYPE_POST,
    /** Цена в рублях; только у объявлений. */
    val price: Double? = null,
    /** Обоснование цены (небольшой текст) — только у объявлений. */
    val priceJustification: String = "",
    /** Торг уместен — только у объявлений. */
    val bargaining: Boolean = false,
    /** Возможные способы доставки — только у объявлений. */
    val delivery: List<String> = emptyList()
) {
    val coverUrl: String?
        get() = imageUrls.firstOrNull()

    val isListing: Boolean
        get() = type == TYPE_LISTING

    /** Цена для отображения: «1 500 ₽»; null — если цена не задана. */
    val priceLabel: String?
        get() = price?.let { value -> formatPrice(value) }

    /** Способы доставки одной строкой: «Яндекс Доставка, СДЕК». */
    val deliveryLabel: String
        get() = delivery.joinToString(", ")

    companion object {
        const val TYPE_POST = "post"
        const val TYPE_LISTING = "listing"

        /** Список способов доставки, доступных в объявлении. */
        val DELIVERY_OPTIONS = listOf(
            "Яндекс Доставка",
            "СДЕК",
            "Почта России"
        )

        /** 1500 → «1 500 ₽», 1500.5 → «1 500,5 ₽». */
        fun formatPrice(value: Double): String {
            val format = NumberFormat.getNumberInstance(Locale.getDefault())
            format.maximumFractionDigits = if (value % 1.0 == 0.0) 0 else 2
            return "${format.format(value)} ₽"
        }
    }
}
