import java.util.Properties

// API-ключ Яндекс.Карт (MapKit): берётся из local.properties (YANDEX_MAPKIT_API_KEY=...).
// Получить бесплатный ключ: https://developer.yandex.ru/ -> Приложения -> Добавить приложение
// -> вкладка "iOS/Android API" -> создать ключ доступа MapKit.
val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) {
        file.inputStream().use { load(it) }
    }
}
val yandexMapkitApiKey: String = localProperties.getProperty("YANDEX_MAPKIT_API_KEY", "")

plugins {
    alias(libs.plugins.android.application)
    //alias(libs.plugins.kotlin.android)
    alias(libs.plugins.google.services)
}

android {
    namespace = "com.example.customme"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.example.customme"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        manifestPlaceholders["mapkitApiKey"] = yandexMapkitApiKey

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            optimization {
                enable = false
            }
        }
    }

    buildFeatures {
        viewBinding = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    /*kotlinOptions {
        jvmTarget = "17"
    }*/
}

dependencies {
    implementation(libs.androidx.activity.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.core.ktx)
    implementation(libs.material)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)

    // RecyclerView + ViewPager2
    implementation(libs.recyclerview)
    implementation(libs.viewpager2)

    // Navigation (XML-вариант)
    implementation(libs.navigation.fragment.ktx)
    implementation(libs.navigation.ui.ktx)

    // Lifecycle + ViewModel
    implementation(libs.lifecycle.viewmodel.ktx)
    implementation(libs.lifecycle.livedata.ktx)
    implementation(libs.lifecycle.runtime.ktx)
    implementation(libs.fragment.ktx)

    // Coroutines
    implementation(libs.coroutines.android)
    implementation(libs.coroutines.play.services)

    // Coil
    implementation(libs.coil)

    // EXIF-ориентация фото (чтобы загруженные картинки не поворачивались)
    implementation(libs.androidx.exifinterface)

    // Firebase (BOM — единая версия)
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    implementation(libs.firebase.firestore)
    implementation(libs.firebase.storage)
    implementation(libs.firebase.messaging)

    // Maps — Yandex MapKit (карта пунктов приёма)
    implementation(libs.yandex.mapkit)

}