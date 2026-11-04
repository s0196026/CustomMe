package com.example.customme

import android.app.Application
import android.content.pm.PackageManager
import android.util.Log
import com.yandex.mapkit.MapKitFactory

/**
 * Инициализация сторонних SDK до создания первых экранов.
 * MapKit нужен до появления MapView.
 */
class CustomMeApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        initializeMapKit()
    }

    /**
     * Ключ MapKit лежит в манифесте (meta-data подставляется из local.properties),
     * но initialize() его оттуда не читает — нужно передать ключ явно.
     * Без ключа пропускаем инициализацию, чтобы приложение всё равно запускалось.
     */
    private fun initializeMapKit() {
        val apiKey = readMapKitApiKey()

        if (apiKey.isBlank()) {
            mapKitAvailable = false
            Log.w(TAG, "API-ключ MapKit не задан — карта пунктов приёма будет недоступна")
            return
        }

        try {
            MapKitFactory.setApiKey(apiKey)
            MapKitFactory.initialize(this)
            mapKitAvailable = true
        } catch (error: Throwable) {
            // Не роняем всё приложение, если MapKit не смог стартовать.
            mapKitAvailable = false
            Log.e(TAG, "Не удалось инициализировать MapKit", error)
        }
    }

    /** Достаёт ключ MapKit из meta-data манифеста. */
    private fun readMapKitApiKey(): String = runCatching {
        val appInfo = packageManager.getApplicationInfo(packageName, PackageManager.GET_META_DATA)
        appInfo.metaData?.getString(META_DATA_API_KEY).orEmpty()
    }.getOrDefault("")

    companion object {
        private const val TAG = "CustomMeApp"
        private const val META_DATA_API_KEY = "com.yandex.mapkit.apikey"

        /**
         * false, если MapKit не инициализирован (нет ключа или ошибка старта).
         * Экран карты в этом случае показывает сообщение вместо падения.
         */
        @Volatile
        var mapKitAvailable: Boolean = false
            private set
    }
}
