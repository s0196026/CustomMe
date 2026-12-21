package com.example.customme

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import com.example.customme.databinding.FragmentMapBinding
import com.yandex.mapkit.Animation
import com.yandex.mapkit.GeoObject
import com.yandex.mapkit.MapKitFactory
import com.yandex.mapkit.geometry.BoundingBox
import com.yandex.mapkit.geometry.Geometry
import com.yandex.mapkit.geometry.Point
import com.yandex.mapkit.map.CameraPosition
import com.yandex.mapkit.map.IconStyle
import com.yandex.mapkit.map.MapObjectTapListener
import com.yandex.mapkit.search.BusinessObjectMetadata
import com.yandex.mapkit.search.Response
import com.yandex.mapkit.search.SearchFactory
import com.yandex.mapkit.search.SearchManager
import com.yandex.mapkit.search.SearchManagerType
import com.yandex.mapkit.search.SearchOptions
import com.yandex.mapkit.search.SearchType
import com.yandex.mapkit.search.Session
import com.yandex.runtime.Error
import com.yandex.runtime.image.ImageProvider
import java.lang.ref.WeakReference

/**
 * Экран «Пункты приёма»: карта открывается с поисковым запросом
 * «пункты приёма одежды», отмечает найденные организации и пункты
 * из файла [DropOffPoints].
 *
 * Поиск выполняется один раз — при открытии экрана (см. [submitSearch]).
 */
class MapFragment : Fragment(R.layout.fragment_map) {

    private var _binding: FragmentMapBinding? = null
    private val binding get() = _binding!!

    /** Камера уже наведена на город — чтобы не сбрасывать позицию при возврате на экран. */
    private var cameraInitialized = false

    /** Поиск отправлен для текущего view — при пересоздании view ищем заново. */
    private var searchSubmitted = false

    /** Менеджер поиска создаётся один раз после инициализации MapKit. */
    private var searchManager: SearchManager? = null

    /**
     * Сессию поиска обязан хранить сам клиент — иначе MapKit
     * может автоматически отменить выполняемый запрос
     * (см. документацию, раздел «Сессия поиска»).
     */
    private var searchSession: Session? = null

    /**
     * MapKit держит слушателя нажатий через WeakReference,
     * поэтому сильную ссылку храним здесь, чтобы не «слетел» при сборке мусора.
     */
    private val tapListener = MapObjectTapListener { mapObject, _ ->
        (mapObject.userData as? DropOffPoint)?.let(::showPoint)
        true
    }

    /** Запрос разрешения на геолокацию при первом обращении к карте. */
    private lateinit var requestLocationPermission: ActivityResultLauncher<String>

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        requestLocationPermission = registerForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { granted ->
            // Карта и поиск работают и без разрешения — просто сообщаем,
            // что местоположение показано не будет.
            if (!granted) {
                context?.let {
                    Toast.makeText(
                        it,
                        "без доступа к геолокации карта не покажет ваше местоположение",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentMapBinding.bind(view)

        binding.btnBack.setOnClickListener {
            parentFragmentManager.popBackStack()
        }

        binding.btnCloseCard.setOnClickListener {
            binding.cardPoint.isVisible = false
        }

        // Если MapKit не смог стартовать (нет ключа / ошибка SDK) — показываем
        // сообщение вместо падения или пустого экрана карты.
        if (!CustomMeApplication.mapKitAvailable) {
            binding.tvMapUnavailable.isVisible = true
        }

        // Первое открытие карты — запрашиваем доступ к геолокации;
        // после выдачи разрешения диалог больше не показывается.
        ensureLocationPermission()
    }

    /** Запрашивает разрешение на геолокацию, если оно ещё не выдано. */
    private fun ensureLocationPermission() {
        if (hasLocationPermission()) return
        requestLocationPermission.launch(Manifest.permission.ACCESS_FINE_LOCATION)
    }

    /**
     * Точное или приблизительное положение — любое подходит для карты.
     * На Android 12+ в диалоге можно выбрать «примерное» (COARSE),
     * поэтому проверяем оба разрешения, чтобы не спрашивать повторно.
     */
    private fun hasLocationPermission(): Boolean {
        val currentContext = context ?: return false

        return ContextCompat.checkSelfPermission(
            currentContext, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(
                currentContext, Manifest.permission.ACCESS_COARSE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
    }

    override fun onStart() {
        super.onStart()

        // Без onStart() у MapKitFactory карта не будет отображаться (см. документацию
        // «Начало работы с MapKit для Android», Шаг 4).
        MapKitFactory.getInstance().onStart()
        binding.mapView.onStart()

        // Наводим камеру только после onStart() — до этого MapKit не применяет move().
        if (!cameraInitialized) {
            cameraInitialized = true
            moveToCityCenter()
            // Пункты из файла рисуем один раз на созданный view.
            showFilePoints()
        }

        // Открываем карту с запросом «пункты приёма одежды».
        if (!searchSubmitted && CustomMeApplication.mapKitAvailable) {
            searchSubmitted = true
            submitSearch()
        }
    }

    override fun onStop() {
        binding.mapView.onStop()
        MapKitFactory.getInstance().onStop()
        super.onStop()
    }

    /** Отправляет поисковый запрос «пункты приёма одежды» в районе города. */
    private fun submitSearch() {
        val manager = searchManager ?: SearchFactory.getInstance()
            .createSearchManager(SearchManagerType.COMBINED)
            .also { searchManager = it }

        val searchOptions = SearchOptions().apply {
            // Ищем только организации, без топонимов.
            searchTypes = SearchType.BIZ.value
            resultPageSize = RESULT_PAGE_SIZE
        }

        searchSession = manager.submit(
            SEARCH_QUERY,
            searchArea(),
            searchOptions,
            object : Session.SearchListener {
                override fun onSearchResponse(response: Response) {
                    showSearchResults(response)
                }

                override fun onSearchError(error: Error) {
                    Log.w(TAG, "поиск «$SEARCH_QUERY» не удался: $error")
                    if (_binding != null) {
                        Toast.makeText(
                            context ?: return,
                            "не удалось загрузить пункты приёма",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
        )
    }

    /**
     * Область поиска — район вокруг центра города из [DropOffPoints].
     * Фиксированная область (а не видимая область карты) нужна, чтобы запрос
     * не зависел от положения камеры во время анимации открытия экрана.
     */
    private fun searchArea(): Geometry {
        val southWest = Point(
            DropOffPoints.DEFAULT_LATITUDE - SEARCH_AREA_LAT_DEG,
            DropOffPoints.DEFAULT_LONGITUDE - SEARCH_AREA_LON_DEG
        )
        val northEast = Point(
            DropOffPoints.DEFAULT_LATITUDE + SEARCH_AREA_LAT_DEG,
            DropOffPoints.DEFAULT_LONGITUDE + SEARCH_AREA_LON_DEG
        )
        return Geometry.fromBoundingBox(BoundingBox(southWest, northEast))
    }

    /** Ставит метки на все пункты приёма из файла [DropOffPoints.all]. */
    @Suppress("DEPRECATION") // В MapKit 4.45.x все addPlacemark помечены deprecated, альтернативы в SDK нет.
    private fun showFilePoints() {
        if (_binding == null) return

        val map = binding.mapView.mapWindow.map
        val icon = createMarkerIcon()

        DropOffPoints.all.forEach { place ->
            val point = Point(place.latitude, place.longitude)
            val placemark = map.mapObjects.addPlacemark(point, icon, IconStyle())
            placemark.setUserData(place)
            placemark.addTapListener(WeakReference(tapListener))
        }
    }

    /** Ставит зелёные метки на все найденные пункты приёма. */
    @Suppress("DEPRECATION") // В MapKit 4.45.x все addPlacemark помечены deprecated, альтернативы в SDK нет.
    private fun showSearchResults(response: Response) {
        if (_binding == null) return

        val map = binding.mapView.mapWindow.map
        val icon = createMarkerIcon()

        val geoObjects = response.collection.children.mapNotNull { it.obj }

        geoObjects.forEach { geoObject ->
            // У организаций геометрия — точка; если её нет, метку не ставим.
            val point = geoObject.geometry.firstOrNull()?.point ?: return@forEach
            val place = geoObject.toDropOffPoint(point)

            val placemark = map.mapObjects.addPlacemark(point, icon, IconStyle())

            // Данные пункта храним в самой метке — достаём при нажатии.
            placemark.setUserData(place)
            placemark.addTapListener(WeakReference(tapListener))
        }

        if (geoObjects.isEmpty()) {
            Toast.makeText(context ?: return, "пункты приёма не найдены", Toast.LENGTH_SHORT).show()
            return
        }

        // Наводим камеру так, чтобы все найденные пункты попали в вид.
        response.metadata.boundingBox?.let { box ->
            val camera = map.cameraPosition(Geometry.fromBoundingBox(box))
            map.move(camera, Animation(Animation.Type.LINEAR, 0.4f))
        }
    }

    /**
     * Иконка метки для MapKit.
     *
     * Важно: MapKit (ImageProvider) грузит картинки меток нативно и НЕ понимает
     * векторные (XML) drawable — такая иконка не отображается на карте.
     * Поэтому рисуем векторную иконку [R.drawable.ic_map_point_green] в Bitmap
     * и передаём его через ImageProvider.fromBitmap().
     */
    private fun createMarkerIcon(): ImageProvider {
        val drawable = AppCompatResources.getDrawable(requireContext(), R.drawable.ic_map_point_green)
            ?: error("не удалось загрузить иконку метки")

        val sizePx = (MARKER_SIZE_DP * resources.displayMetrics.density).toInt()
            .coerceAtLeast(1)

        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        drawable.setBounds(0, 0, sizePx, sizePx)
        drawable.draw(Canvas(bitmap))

        return ImageProvider.fromBitmap(bitmap)
    }

    /** Переводит найденную организацию в модель карточки пункта. */
    private fun GeoObject.toDropOffPoint(point: Point): DropOffPoint {
        val business = metadataContainer.getItem(BusinessObjectMetadata::class.java)

        val title = business?.name ?: name ?: ""
        val address = business?.address?.formattedAddress ?: descriptionText ?: ""
        val categories = business?.categories?.joinToString(", ") { it.name } ?: ""
        val hours = business?.workingHours?.text ?: business?.workingHours?.state?.text ?: ""

        return DropOffPoint(
            name = title,
            address = address,
            whatWeTake = categories,
            hours = hours,
            latitude = point.latitude,
            longitude = point.longitude,
            fromSearch = true
        )
    }

    /** Показывает карточку пункта и наводит камеру на него. */
    private fun showPoint(point: DropOffPoint) {
        if (_binding == null) return

        binding.tvPointName.text = point.name

        binding.tvPointAddress.text = point.address
        binding.tvPointAddress.isVisible = point.address.isNotBlank()

        // Для результатов поиска — категории Яндекса, для пунктов из файла — состав вещей.
        binding.tvPointTake.text = if (point.fromSearch) {
            "категории: ${point.whatWeTake}"
        } else {
            "принимают: ${point.whatWeTake}"
        }
        binding.tvPointTake.isVisible = point.whatWeTake.isNotBlank()

        binding.tvPointHours.text = point.hours
        binding.tvPointHours.isVisible = point.hours.isNotBlank()

        binding.cardPoint.isVisible = true

        moveCamera(Point(point.latitude, point.longitude), ZOOM_ON_POINT)
    }

    private fun moveToCityCenter() {
        moveCamera(
            Point(DropOffPoints.DEFAULT_LATITUDE, DropOffPoints.DEFAULT_LONGITUDE),
            DropOffPoints.DEFAULT_ZOOM
        )
    }

    private fun moveCamera(target: Point, zoom: Float) {
        if (_binding == null) return

        val camera = CameraPosition(target, zoom, 0f, 0f)
        binding.mapView.mapWindow.map.move(camera, Animation(Animation.Type.LINEAR, 0.4f))
    }

    override fun onDestroyView() {
        // Сессия поиска больше не нужна — прерываем, чтобы не висела в памяти.
        searchSession?.cancel()
        searchSession = null
        searchManager = null

        // View пересоздаётся — камеру и поиск нужно выполнить заново.
        cameraInitialized = false
        searchSubmitted = false

        super.onDestroyView()
        _binding?.mapView?.destroy()
        _binding = null
    }

    private companion object {
        const val TAG = "MapFragment"

        /** Запрос, с которым открывается карта. */
        const val SEARCH_QUERY = "пункты приёма одежды"

        /** Сколько результатов запрашивать за раз. */
        const val RESULT_PAGE_SIZE = 32

        /** Насколько вокруг центра города искать пункты (в градусах). */
        const val SEARCH_AREA_LAT_DEG = 0.15
        const val SEARCH_AREA_LON_DEG = 0.2

        /** На каком масштабе показывать точку при нажатии на метку. */
        const val ZOOM_ON_POINT = 16f

        /** Размер метки на карте в dp (иконка в векторе — 36dp). */
        const val MARKER_SIZE_DP = 36f
    }
}
