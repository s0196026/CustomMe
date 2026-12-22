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
import com.yandex.mapkit.location.Location
import com.yandex.mapkit.location.LocationListener
import com.yandex.mapkit.location.LocationStatus
import com.yandex.mapkit.search.BusinessObjectMetadata
import com.yandex.mapkit.search.Response
import com.yandex.mapkit.search.SearchFactory
import com.yandex.mapkit.search.SearchManager
import com.yandex.mapkit.search.SearchManagerType
import com.yandex.mapkit.search.SearchOptions
import com.yandex.mapkit.search.SearchType
import com.yandex.mapkit.search.Session
import com.yandex.mapkit.user_location.UserLocationLayer
import com.yandex.runtime.Error
import com.yandex.runtime.image.ImageProvider
import java.lang.ref.WeakReference

/**
 * Экран «Пункты приёма»: карта открывается с поисковым запросом
 * «пункты приёма одежды», отмечает найденные организации и пункты
 * из файла [DropOffPoints].
 *
 * До выдачи разрешения на геолокацию карта не открывается — показывается
 * экран-гейт с кнопкой запроса. После выдачи камера наводится на
 * местоположение пользователя, синий маркер отмечает его на карте,
 * а поиск выполняется в районе местоположения.
 */
class MapFragment : Fragment(R.layout.fragment_map) {

    private var _binding: FragmentMapBinding? = null
    private val binding get() = _binding!!

    /** Карта инициализирована для текущего view — камера, метки, поиск. */
    private var mapOpened = false

    /** Поиск отправлен для текущего view — при пересоздании view ищем заново. */
    private var searchSubmitted = false

    /** Местоположение пользователя получено (или таймаут истёк — взят город). */
    private var locationResolved = false

    /** Точка привязки камеры и поиска: геолокация пользователя либо город. */
    private var searchCenter: Point? = null

    /** Экран активен (между onStart и onStop) — камера применяется только при этом. */
    private var started = false

    /** Слой с местоположением пользователя (синий маркер на карте). */
    private var userLocationLayer: UserLocationLayer? = null

    /** Одноразовый запрос геолокации — слушателя держим сильной ссылкой. */
    private var locationManager: com.yandex.mapkit.location.LocationManager? = null
    private var locationListener: LocationListener? = null

    /** Отложенный запасной вариант: нет геолокации за отведённое время — город. */
    private val locationTimeout = Runnable {
        if (_binding == null || locationResolved) return@Runnable
        resolveLocation(null)
    }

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

    /** Системный диалог уже запрашивался — при отказе остаётся кнопка на гейте. */
    private var permissionRequested = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        requestLocationPermission = registerForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { granted ->
            if (granted) {
                // Разрешение выдано — открываем карту и наводим на местоположение.
                // Если экран сейчас остановлен, откроет onStart().
                if (started) openMap()
            } else {
                context?.let {
                    Toast.makeText(
                        it,
                        "без разрешения на геолокацию карта не откроется",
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

        binding.btnGrantPermission.setOnClickListener {
            requestLocationPermission.launch(Manifest.permission.ACCESS_FINE_LOCATION)
        }

        // Если MapKit не смог стартовать (нет ключа / ошибка SDK) — показываем
        // сообщение вместо падения или пустого экрана карты.
        if (!CustomMeApplication.mapKitAvailable) {
            binding.tvMapUnavailable.isVisible = true
        }

        // До выдачи разрешения карта скрыта — показан экран-гейт
        // с кнопкой запроса геолокации. При первом открытии экрана
        // системный диалог запрашиваем сразу; при отказе остаётся гейт
        // с кнопкой повторного запроса.
        if (hasLocationPermission()) {
            binding.permissionGate.isVisible = false
            binding.mapView.isVisible = true
        } else {
            binding.permissionGate.isVisible = true
            binding.mapView.isVisible = false
            if (!permissionRequested) {
                permissionRequested = true
                requestLocationPermission.launch(Manifest.permission.ACCESS_FINE_LOCATION)
            }
        }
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
        started = true

        // Без onStart() у MapKitFactory карта не будет отображаться (см. документацию
        // «Начало работы с MapKit для Android», Шаг 4).
        MapKitFactory.getInstance().onStart()
        binding.mapView.onStart()

        // Разрешение уже выдано (например, возврат на экран) — открываем карту.
        // Без разрешения mapView остаётся скрытым, виден экран-гейт.
        if (hasLocationPermission()) {
            openMap()
        }
    }

    override fun onStop() {
        started = false
        binding.mapView.removeCallbacks(locationTimeout)
        binding.mapView.onStop()
        MapKitFactory.getInstance().onStop()
        super.onStop()
    }

    /**
     * Открывает карту после выдачи разрешения: показывает mapView,
     * ставит метки пунктов, включает слой местоположения пользователя
     * и запрашивает геолокацию (без неё — таймаут и город по умолчанию).
     */
    private fun openMap() {
        if (_binding == null || mapOpened || !CustomMeApplication.mapKitAvailable) return
        mapOpened = true

        binding.permissionGate.isVisible = false
        binding.mapView.isVisible = true

        // Метки пунктов из файла — до геолокации, они не зависят от камеры.
        showFilePoints()

        // Синий маркер местоположения пользователя на карте.
        userLocationLayer = MapKitFactory.getInstance()
            .createUserLocationLayer(binding.mapView.mapWindow)
            .apply {
                isVisible = true
                setAutoZoomEnabled(false)
            }

        requestUserLocation()
    }

    /**
     * Один запрос местоположения: при успехе камера и поиск привязываются
     * к пользователю, при молчании GPS за [LOCATION_TIMEOUT_MS] — к городу
     * из [DropOffPoints].
     */
    private fun requestUserLocation() {
        if (_binding == null || locationResolved) return

        val listener = object : LocationListener {
            override fun onLocationUpdated(location: Location) {
                // Колбэк MapKit может прийти вне главного потока —
                // переносим на UI-поток view.
                _binding?.root?.post { resolveLocation(location.position) }
            }

            override fun onLocationStatusUpdated(status: LocationStatus) = Unit
        }
        locationListener = listener

        locationManager = MapKitFactory.getInstance().createLocationManager()
        locationManager?.requestSingleUpdate(WeakReference(listener))

        binding.mapView.postDelayed(locationTimeout, LOCATION_TIMEOUT_MS)
    }

    /**
     * Фиксирует точку привязки: геолокацию пользователя либо (по таймауту)
     * центр города. Наводит камеру и запускает поиск «пункты приёма одежды»
     * в районе этой точки. Вызывается один раз.
     */
    private fun resolveLocation(point: Point?) {
        if (_binding == null || locationResolved) return
        locationResolved = true
        binding.mapView.removeCallbacks(locationTimeout)

        val fallback = Point(DropOffPoints.DEFAULT_LATITUDE, DropOffPoints.DEFAULT_LONGITUDE)
        val center = point ?: fallback
        searchCenter = center

        moveCamera(center, if (point != null) ZOOM_ON_USER else DropOffPoints.DEFAULT_ZOOM)

        // Открываем карту с запросом «пункты приёма одежды» вокруг центра.
        if (!searchSubmitted && CustomMeApplication.mapKitAvailable) {
            searchSubmitted = true
            submitSearch()
        }
    }

    /** Отправляет поисковый запрос «пункты приёма одежды» в районе [searchCenter]. */
    private fun submitSearch() {
        val center = searchCenter ?: return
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
            searchArea(center),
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
     * Область поиска — район вокруг точки [center] (геолокация пользователя
     * либо город по умолчанию). Фиксированная область (а не видимая область
     * карты) нужна, чтобы запрос не зависел от положения камеры во время
     * анимации открытия экрана.
     */
    private fun searchArea(center: Point): Geometry {
        val southWest = Point(
            center.latitude - SEARCH_AREA_LAT_DEG,
            center.longitude - SEARCH_AREA_LON_DEG
        )
        val northEast = Point(
            center.latitude + SEARCH_AREA_LAT_DEG,
            center.longitude + SEARCH_AREA_LON_DEG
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
            // Метки из файла DropOffPoints на карте есть всегда — тост о «не найденных»
            // пунктах вводил бы в заблуждение, пишем только в лог.
            Log.i(TAG, "поиск «$SEARCH_QUERY» не дал организаций в районе ${response.metadata.boundingBox}")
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

        // Запрос геолокации и таймаут — отвязываем от уничтожаемого view.
        binding.mapView.removeCallbacks(locationTimeout)
        locationListener?.let { listener ->
            locationManager?.unsubscribe(WeakReference(listener))
        }
        locationListener = null
        locationManager = null
        userLocationLayer?.isVisible = false
        userLocationLayer = null

        // View пересоздаётся — геолокацию, камеру и поиск нужно выполнить заново.
        mapOpened = false
        locationResolved = false
        searchCenter = null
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

        /** Масштаб при наводке камеры на местоположение пользователя. */
        const val ZOOM_ON_USER = 14f

        /** Сколько ждать геолокацию, прежде чем открыть карту на городе (мс). */
        const val LOCATION_TIMEOUT_MS = 5_000L

        /** Размер метки на карте в dp (иконка в векторе — 36dp). */
        const val MARKER_SIZE_DP = 36f
    }
}
