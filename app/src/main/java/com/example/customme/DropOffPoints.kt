package com.example.customme

data class DropOffPoint(
    val name: String,
    val address: String,
    val whatWeTake: String,
    val hours: String,
    val latitude: Double,
    val longitude: Double,
    /** true — пункт найден поиском (в whatWeTake категории), false — из файла. */
    val fromSearch: Boolean = false
)

object DropOffPoints {

    val all: List<DropOffPoint> = listOf(
        DropOffPoint(
            name = "Экоцентр",
            address = "Одесская улица, 48 лит Б",
            whatWeTake = "одежда, обувь, текстиль",
            hours = "ежедневно 12:00–20:00",
            latitude = 45.049017,
            longitude = 38.984324
        ),
        DropOffPoint(
            name = "Snova",
            address = "Красная улица, 139, 1 этаж",
            whatWeTake = "одежда",
            hours = "вт-сб 10:00–14:00",
            latitude = 45.044905,
            longitude = 38.976522
        ),
        DropOffPoint(
            name = "Сундучок помощи",
            address = "Октябрьская улица, 93, 1 этаж",
            whatWeTake = "одежда, обувь, игрушки",
            hours = "пн–пт 09:00–19:00",
            latitude = 45.026922,
            longitude = 38.96656
        ),
        DropOffPoint(
            name = "Центр гуманитарной помощи при Свято-Ильинском храме»",
            address = "ул. Ленина, 56",
            whatWeTake = "одежда, обувь, детские вещи",
            hours = "вт-пт 10:00-17:00, сб-вс 10:00-16:00",
            latitude = 45.026218,
            longitude = 38.964111
        ),
        DropOffPoint(
            name = "Табрис Экобокс",
            address = "Кубанская набережная, 25 подземная парковка",
            whatWeTake = "одежда",
            hours = "крулосуточно",
            latitude = 45.022244,
            longitude = 38.959061
        ),
        DropOffPoint(
            name = "Вещи добрые»",
            address = "Улица Леваневского, 185Б, 1 этаж",
            whatWeTake = "одежда, текстиль, обувь",
            hours = "пн-пт 06:30-23:00, сб-вс 08:00-22:00",
            latitude = 45.039416,
            longitude = 38.986222
        ),
        DropOffPoint(
            name = "Пункт приема одежды и вещей »",
            address = "Улица Шоссе Нефтяников, 18 к1, 1 этаж",
            whatWeTake = "одежда",
            hours = "ежедневно 09:00-21:00",
            latitude = 45.062227,
            longitude = 38.982907
        ),
        DropOffPoint(
            name = "Штрих-Маркет. Круг друзей",
            address = "Таманская улица, 153 к6, 1 этаж, Черёмушки м-н",
            whatWeTake = "одежда",
            hours = "пн-пт 09:00–18:00",
            latitude = 45.023654,
            longitude = 39.013485
        ),
        DropOffPoint(
            name = "Экотекстиль",
            address = "Полины Осипенко, 145",
            whatWeTake = "одежда",
            hours = "круглосуточно",
            latitude = 45.018647,
            longitude = 39.019312
        ),
        DropOffPoint(
            name = "Вещи добрые",
            address = "Ставропольская улица, 222",
            whatWeTake = "одежда, обувь, бутылки, пакеты, батарейки",
            hours = "крулосуточно",
            latitude = 45.018875,
            longitude = 39.029365
        ),
        DropOffPoint(
            name = "Вещи добрые»",
            address = "улица 40 лет Победы",
            whatWeTake = "одежда",
            hours = "круглосуточно",
            latitude = 45.055457,
            longitude = 39.018657
        ),
        DropOffPoint(
            name = "Вещи добрые»",
            address = "Улица Тургенева, 138/6, подземная парковка",
            whatWeTake = "одежда",
            hours = "круглосуточно",
            latitude = 45.060405,
            longitude = 38.962042
        ),
        DropOffPoint(
            name = "Вещи добрые»",
            address = "Российская улица, 257, Гипер Лента",
            whatWeTake = "одежда",
            hours = "круглосуточно",
            latitude = 45.087473,
            longitude = 39.012976
        ),
        DropOffPoint(
            name = "Вещи добрые»",
            address = "Кубанская набережная, 1, 1 этаж",
            whatWeTake = "одежда",
            hours = "круглосуточно",
            latitude = 45.014851,
            longitude = 38.957378
        ),
        DropOffPoint(
            name = "Вещи добрые»",
            address = "Улица Красных Партизан, 173, 1 этаж",
            whatWeTake = "одежда",
            hours = "круглосуточно",
            latitude = 45.058323,
            longitude = 38.928117
        ),
        DropOffPoint(
            name = "Вещи добрые»",
            address = "Улица им. Калинина, 13 к58, цокольный этаж",
            whatWeTake = "одежда",
            hours = "круглосуточно",
            latitude = 45.041661,
            longitude = 38.918469
        ),
        DropOffPoint(
            name = "Вещи добрые»",
            address = "СТЦ МЕГА, Тургеневское шоссе, 27, 1 этаж",
            whatWeTake = "одежда",
            hours = "круглосуточно",
            latitude = 45.012602,
            longitude = 38.930618
        ),
        DropOffPoint(
            name = "Вещи добрые»",
            address = "Улица Марины Цветаевой, 15, 1 этаж",
            whatWeTake = "одежда",
            hours = "круглосуточно",
            latitude = 45.11345,
            longitude = 38.92199
        ),
        DropOffPoint(
            name = "Вещи добрые»",
            address = "Улица Марины Цветаевой, 15, 1 этаж",
            whatWeTake = "одежда",
            hours = "круглосуточно",
            latitude = 45.11345,
            longitude = 38.92199
        )
    )

    const val DEFAULT_LATITUDE = 45.0393
    const val DEFAULT_LONGITUDE = 38.9753
    const val DEFAULT_ZOOM = 12f
}
