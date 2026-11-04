package com.example.customme

/**
 * Пункт приёма вторсырья (одежды и обуви).
 *
 * ВНИМАНИЕ: список ниже — демо-данные для проверки карты.
 * Координаты примерные, адреса — реальные точки города.
 * Замените на свои пункты приёма (или перенесите данные в Firestore).
 */
data class DropOffPoint(
    val name: String,
    val address: String,
    val whatWeTake: String,
    val hours: String,
    val latitude: Double,
    val longitude: Double
)

object DropOffPoints {

    /** Пункты приёма в Краснодаре. */
    val all: List<DropOffPoint> = listOf(
        DropOffPoint(
            name = "Пункт приёма «Красная»",
            address = "ул. Красная, 151 (ТЦ «Красна»)",
            whatWeTake = "одежда, обувь, текстиль",
            hours = "пн–сб 10:00–20:00",
            latitude = 45.0459,
            longitude = 38.9745
        ),
        DropOffPoint(
            name = "Пункт приёма «Набережная»",
            address = "ул. Кубанская наб., 24 (ТРЦ «Галерея Краснодар»)",
            whatWeTake = "одежда, обувь, аксессуары",
            hours = "ежедневно 10:00–22:00",
            latitude = 45.0402,
            longitude = 38.9665
        ),
        DropOffPoint(
            name = "Пункт приёма «Северный»",
            address = "ул. Северная, 321",
            whatWeTake = "одежда, постельное бельё",
            hours = "пн–пт 09:00–19:00",
            latitude = 45.0672,
            longitude = 38.9833
        ),
        DropOffPoint(
            name = "Пункт приёма «Ленина»",
            address = "ул. Ленина, 56",
            whatWeTake = "одежда, обувь, детские вещи",
            hours = "ежедневно 10:00–21:00",
            latitude = 45.0397,
            longitude = 38.9749
        ),
        DropOffPoint(
            name = "Пункт приёма «Российская»",
            address = "ул. Российская, 251",
            whatWeTake = "одежда, обувь, сумки",
            hours = "пн–сб 10:00–20:00",
            latitude = 45.0537,
            longitude = 38.9816
        ),
        DropOffPoint(
            name = "Пункт приёма «Артиллерийская»",
            address = "ул. Артиллерийская, 161",
            whatWeTake = "одежда, текстиль, обувь",
            hours = "пн–пт 10:00–19:00",
            latitude = 45.0547,
            longitude = 38.9677
        )
    )

    /** Центр карты по умолчанию — Краснодар. */
    const val DEFAULT_LATITUDE = 45.0393
    const val DEFAULT_LONGITUDE = 38.9753
    const val DEFAULT_ZOOM = 12f
}
