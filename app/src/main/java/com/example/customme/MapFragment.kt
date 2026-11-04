package com.example.customme

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Bundle
import android.view.View
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import com.example.customme.databinding.FragmentMapBinding
import com.yandex.mapkit.Animation
import com.yandex.mapkit.MapKitFactory
import com.yandex.mapkit.geometry.Point
import com.yandex.mapkit.map.CameraPosition
import com.yandex.mapkit.map.IconStyle
import com.yandex.mapkit.map.MapObjectTapListener
import com.yandex.runtime.image.ImageProvider
import java.lang.ref.WeakReference

/**
 * Экран «Пункты приёма»: карта с отмеченными пунктами приёма одежды.
 * Список пунктов задан в DropOffPoints.
 */
class MapFragment : Fragment(R.layout.fragment_map) {

    private var _binding: FragmentMapBinding? = null
    private val binding get() = _binding!!

    /** Камера уже наведена на город — чтобы не сбрасывать позицию при возврате на экран. */
    private var cameraInitialized = false

    /**
     * MapKit держит слушателя нажатий через WeakReference,
     * поэтому сильную ссылку храним здесь, чтобы не «слетел» при сборке мусора.
     */
    private val tapListener = MapObjectTapListener { mapObject, _ ->
        (mapObject.userData as? DropOffPoint)?.let(::showPoint)
        true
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
        if (CustomMeApplication.mapKitAvailable) {
            addPlacemarks()
        } else {
            binding.tvMapUnavailable.isVisible = true
        }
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
        }
    }

    override fun onStop() {
        binding.mapView.onStop()
        MapKitFactory.getInstance().onStop()
        super.onStop()
    }

    /** Ставит зелёные метки на все пункты приёма. */
    @Suppress("DEPRECATION") // В MapKit 4.45.x все addPlacemark помечены deprecated, альтернативы в SDK нет.
    private fun addPlacemarks() {
        val mapObjects = binding.mapView.mapWindow.map.mapObjects
        val icon = createMarkerIcon()

        DropOffPoints.all.forEach { dropOffPoint ->
            val placemark = mapObjects.addPlacemark(
                Point(dropOffPoint.latitude, dropOffPoint.longitude),
                icon,
                IconStyle()
            )

            // Данные пункта храним в самой метке — достаём при нажатии.
            placemark.setUserData(dropOffPoint)
            placemark.addTapListener(WeakReference(tapListener))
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

    /** Показывает карточку пункта и наводит камеру на него. */
    private fun showPoint(point: DropOffPoint) {
        if (_binding == null) return

        binding.tvPointName.text = point.name
        binding.tvPointAddress.text = point.address
        binding.tvPointTake.text = "принимают: ${point.whatWeTake}"
        binding.tvPointHours.text = point.hours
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
        super.onDestroyView()
        _binding?.mapView?.destroy()
        _binding = null
    }

    private companion object {
        /** На каком масштабе показывать точку при нажатии на метку. */
        const val ZOOM_ON_POINT = 16f

        /** Размер метки на карте в dp (иконка в векторе — 36dp). */
        const val MARKER_SIZE_DP = 36f
    }
}
