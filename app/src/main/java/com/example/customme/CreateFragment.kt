package com.example.customme

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.customme.databinding.FragmentCreateBinding
import com.google.android.material.chip.Chip
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.launch

class CreateFragment : Fragment(R.layout.fragment_create) {

    private var _binding: FragmentCreateBinding? = null
    private val binding get() = _binding!!

    private var postId: String? = null
    private var originalPost: Post? = null

    /** Редактируемый тип: публикация или объявление (при редактировании уточняется по посту). */
    private var editorType: String = Post.TYPE_POST

    private val selectedTags = mutableListOf<String>()
    private lateinit var tagsAdapter: ArrayAdapter<String>

    /** Выбранные способы доставки — множественный выбор из выпадающего списка. */
    private val selectedDeliveries = mutableSetOf<String>()
    private lateinit var deliveryAdapter: ArrayAdapter<String>

    private val selectedImages = mutableListOf<EditorImage>()
    private lateinit var imagesAdapter: PostImagesAdapter
    private lateinit var pickImages: ActivityResultLauncher<PickVisualMediaRequest>

    /** Запрос разрешения на доступ к галерее при первом открытии. */
    private lateinit var requestGalleryPermission: ActivityResultLauncher<String>

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        postId = arguments?.getString(ARG_POST_ID)?.takeIf { it.isNotBlank() }
        editorType = arguments?.getString(ARG_TYPE) ?: Post.TYPE_POST

        pickImages = registerForActivityResult(
            ActivityResultContracts.PickMultipleVisualMedia(MAX_IMAGES)
        ) { uris ->
            addSelectedImages(uris)
        }

        requestGalleryPermission = registerForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { granted ->
            if (granted) {
                launchImagePicker()
            } else {
                // Фрагмент мог быть откреплён, пока шёл системный диалог.
                context?.let {
                    Toast.makeText(
                        it,
                        "Без доступа к галерее выбрать фотографии нельзя",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentCreateBinding.bind(view)

        setupComplexity()
        setupTags()
        setupDelivery()
        setupImages()
        setupListeners()
        applyEditorType()

        if (postId != null) {
            loadPost()
        }
    }

    /** Заголовки и поля под тип редактора: публикация или объявление. */
    private fun applyEditorType() {
        val isListing = editorType == Post.TYPE_LISTING

        binding.listingFields.isVisible = isListing

        if (postId == null) {
            binding.tvEditorTitle.text =
                if (isListing) "новое объявление" else "новая публикация"
            binding.tvEditorSubtitle.text =
                if (isListing) "опишите товар, который продаёте" else "поделитесь своей кастомизацией"
            binding.btnSave.text = "опубликовать"
        }
    }

    private fun setupComplexity() {
        val adapter = ArrayAdapter(
            requireContext(),
            android.R.layout.simple_list_item_1,
            PostComplexity.ALL
        )
        binding.etComplexity.setAdapter(adapter)
        binding.etComplexity.setOnItemClickListener { _, _, _, _ ->
            binding.tilComplexity.error = null
        }
    }

    private fun setupTags() {
        tagsAdapter = TagsAdapter(requireContext())
        binding.etTags.setAdapter(tagsAdapter)

        binding.etTags.setOnClickListener { binding.etTags.showDropDown() }
        binding.etTags.setOnItemClickListener { _, _, position, _ ->
            val tag = tagsAdapter.getItem(position) ?: return@setOnItemClickListener
            toggleTag(tag)
            binding.etTags.setText("", false)
            binding.etTags.post {
                if (_binding != null) binding.etTags.showDropDown()
            }
        }

        renderTagChips()
    }

    private fun toggleTag(tag: String) {
        if (!selectedTags.remove(tag)) {
            selectedTags.add(tag)
        }
        tagsAdapter.notifyDataSetChanged()
        renderTagChips()
    }

    /**
     * Способы доставки: выпадающий список с множественным выбором —
     * нажатие переключает пункт (галочка), список остаётся открытым,
     * а в поле выводятся все выбранные через запятую.
     */
    private fun setupDelivery() {
        deliveryAdapter = DeliveryAdapter(requireContext())
        binding.etDelivery.setAdapter(deliveryAdapter)

        binding.etDelivery.setOnClickListener { binding.etDelivery.showDropDown() }
        binding.etDelivery.setOnItemClickListener { _, _, position, _ ->
            val option = deliveryAdapter.getItem(position) ?: return@setOnItemClickListener

            if (!selectedDeliveries.remove(option)) {
                selectedDeliveries.add(option)
            }
            deliveryAdapter.notifyDataSetChanged()

            // setText внутри post — иначе AutoCompleteTextView перезапишет
            // поле выбранным пунктом после вызова слушателя.
            binding.etDelivery.post {
                if (_binding == null) return@post
                syncDeliveryText()
                binding.etDelivery.showDropDown()
            }
        }

        syncDeliveryText()
    }

    /** Выводит выбранные способы доставки в поле через запятую. */
    private fun syncDeliveryText() {
        binding.etDelivery.setText(chosenDeliveries().joinToString(", "), false)
    }

    /** Выбранные способы доставки — в порядке [Post.DELIVERY_OPTIONS]. */
    private fun chosenDeliveries(): List<String> =
        Post.DELIVERY_OPTIONS.filter { option -> option in selectedDeliveries }

    private fun renderTagChips() {
        binding.chipGroupTags.removeAllViews()

        selectedTags.forEach { tag ->
            val chip = Chip(requireContext()).apply {
                text = tag
                isCheckable = false
                isCloseIconVisible = true
                chipStrokeWidth = 0f
                setChipBackgroundColorResource(R.color.green_primary)
                setTextColor(ContextCompat.getColor(context, R.color.text_primary))
                setOnCloseIconClickListener {
                    selectedTags.remove(tag)
                    renderTagChips()
                }
            }
            binding.chipGroupTags.addView(chip)
        }
    }

    private fun setupImages() {
        imagesAdapter = PostImagesAdapter { image ->
            selectedImages.remove(image)
            imagesAdapter.submitList(selectedImages.toList())

            if (selectedImages.isEmpty()) {
                Toast.makeText(
                    requireContext(),
                    "Публикация должна содержать хотя бы одну фотографию",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }

        binding.rvImages.layoutManager = LinearLayoutManager(
            requireContext(),
            LinearLayoutManager.HORIZONTAL,
            false
        )
        binding.rvImages.adapter = imagesAdapter
    }

    private fun setupListeners() {
        binding.etTitle.doAfterTextChanged { binding.tilTitle.error = null }

        binding.btnAddImages.setOnClickListener {
            if (selectedImages.size >= MAX_IMAGES) {
                Toast.makeText(
                    requireContext(),
                    "Можно добавить не больше $MAX_IMAGES фото",
                    Toast.LENGTH_SHORT
                ).show()
                return@setOnClickListener
            }

            // Первое открытие галереи — спрашиваем разрешение;
            // после выдачи (и при повторных открытиях) сразу показываем выбор фото.
            if (hasGalleryAccess()) {
                launchImagePicker()
            } else {
                requestGalleryPermission.launch(galleryPermission())
            }
        }

        binding.btnSave.setOnClickListener { savePost() }
    }

    private fun launchImagePicker() {
        pickImages.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    /**
     * Разрешение на чтение галереи: с Android 13 (API 33) — медиафайлы,
     * на более ранних версиях — внешнее хранилище.
     */
    private fun galleryPermission(): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_IMAGES
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }

    /**
     * Есть ли доступ к галерее. На Android 14+ пользователь может разрешить
     * доступ только к выбранным фото («Часть фото») — такой частичный доступ
     * тоже считаем выданным, чтобы не запрашивать разрешение заново.
     */
    private fun hasGalleryAccess(): Boolean {
        val currentContext = context ?: return false

        if (ContextCompat.checkSelfPermission(currentContext, galleryPermission()) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            return true
        }

        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
            ContextCompat.checkSelfPermission(
                currentContext,
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
            ) == PackageManager.PERMISSION_GRANTED
    }

    private fun addSelectedImages(uris: List<Uri>) {
        if (uris.isEmpty()) return

        val freeSlots = MAX_IMAGES - selectedImages.size
        if (freeSlots <= 0) {
            Toast.makeText(
                requireContext(),
                "Можно добавить не больше $MAX_IMAGES фото",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        uris.take(freeSlots).forEach { uri ->
            selectedImages.add(EditorImage(uri = uri))
        }
        imagesAdapter.submitList(selectedImages.toList())

        if (uris.size > freeSlots) {
            Toast.makeText(
                requireContext(),
                "Добавлены только первые $freeSlots фото",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun loadPost() {
        val id = postId ?: return

        setLoading(true)

        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val post = PostRepository.getPost(id)
                    ?: throw IllegalStateException("Публикация не найдена")

                val currentUid = FirebaseAuth.getInstance().currentUser?.uid
                if (post.authorId != currentUid) {
                    throw IllegalStateException("Можно редактировать только свои публикации")
                }

                originalPost = post
                editorType = post.type

                binding.etTitle.setText(post.title)
                binding.etDescription.setText(post.description)
                binding.etComplexity.setText(
                    PostComplexity.normalize(post.complexity)
                        .takeIf { value -> PostComplexity.isKnown(value) }
                        .orEmpty(),
                    false
                )

                // Поля объявления: цена, обоснование, торг, доставка.
                binding.listingFields.isVisible = post.isListing
                if (post.isListing) {
                    binding.etPrice.setText(
                        post.price?.let { value ->
                            if (value % 1.0 == 0.0) value.toLong().toString()
                            else value.toString()
                        } ?: ""
                    )
                    binding.etPriceJustification.setText(post.priceJustification)
                    binding.cbBargaining.isChecked = post.bargaining

                    selectedDeliveries.clear()
                    selectedDeliveries.addAll(post.delivery)
                    deliveryAdapter.notifyDataSetChanged()
                    syncDeliveryText()
                }

                selectedTags.clear()
                selectedTags.addAll(post.tags.distinct())
                tagsAdapter.notifyDataSetChanged()
                renderTagChips()

                selectedImages.clear()
                selectedImages.addAll(post.imageUrls.map { url -> EditorImage(url = url) })
                imagesAdapter.submitList(selectedImages.toList())

                binding.tvEditorTitle.text =
                    if (post.isListing) "редактирование объявления" else "редактирование"
                binding.tvEditorSubtitle.text =
                    if (post.isListing) "измените объявление и сохраните" else "измените публикацию и сохраните"
                binding.btnSave.text = "сохранить изменения"

                setLoading(false)
            } catch (error: Exception) {
                setLoading(false)
                showError(FirebaseErrorMapper.message(error))
            }
        }
    }

    private fun savePost() {
        val title = binding.etTitle.text?.toString()?.trim().orEmpty()
        val description = binding.etDescription.text?.toString()?.trim().orEmpty()
        val tags = selectedTags.toList()
        val complexity = PostComplexity.normalize(
            binding.etComplexity.text?.toString().orEmpty()
        )

        if (!validateTitle(title)) return

        if (complexity !in PostComplexity.ALL) {
            binding.tilComplexity.error = "Выберите сложность"
            return
        }
        binding.tilComplexity.error = null

        // Объявление: обязательная цена и поля доставки/торга.
        val isListing = editorType == Post.TYPE_LISTING
        var price: Double? = null
        var priceJustification = ""
        var bargaining = false
        var delivery = emptyList<String>()

        if (isListing) {
            price = parsePrice()
            if (price == null || price <= 0.0) {
                binding.tilPrice.error = "Укажите цену"
                binding.etPrice.requestFocus()
                return
            }
            binding.tilPrice.error = null

            priceJustification =
                binding.etPriceJustification.text?.toString()?.trim().orEmpty()
            bargaining = binding.cbBargaining.isChecked
            delivery = chosenDeliveries()
        }

        if (postId != null && originalPost == null) {
            showError("Публикация ещё не загружена")
            return
        }

        if (selectedImages.isEmpty()) {
            showError("Добавьте хотя бы одну фотографию")
            return
        }

        binding.tvError.isVisible = false
        setLoading(true)

        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val post = originalPost

                if (post == null) {
                    if (isListing) {
                        PostRepository.createListing(
                            context = requireContext(),
                            title = title,
                            description = description,
                            tags = tags,
                            complexity = complexity,
                            imageUris = selectedImages.mapNotNull { it.uri },
                            price = price ?: 0.0,
                            priceJustification = priceJustification,
                            bargaining = bargaining,
                            delivery = delivery
                        )

                        Toast.makeText(
                            requireContext(),
                            "Объявление добавлено",
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        PostRepository.createPost(
                            context = requireContext(),
                            title = title,
                            description = description,
                            tags = tags,
                            complexity = complexity,
                            imageUris = selectedImages.mapNotNull { it.uri }
                        )

                        Toast.makeText(
                            requireContext(),
                            "Публикация добавлена",
                            Toast.LENGTH_SHORT
                        ).show()
                    }

                    setLoading(false)
                    // Объявление публикуется — сразу открываем вкладку «товары».
                    (activity as? MainActivity)?.showProfileTab(startGoods = isListing)
                } else {
                    val keptImageUrls = selectedImages.mapNotNull { it.url }
                    val newImageUris = selectedImages.mapNotNull { it.uri }
                    val removedImageUrls = post.imageUrls.filterNot { it in keptImageUrls }

                    PostRepository.updatePost(
                        context = requireContext(),
                        post = post,
                        title = title,
                        description = description,
                        tags = tags,
                        complexity = complexity,
                        keptImageUrls = keptImageUrls,
                        newImageUris = newImageUris,
                        removedImageUrls = removedImageUrls,
                        price = price,
                        priceJustification = priceJustification,
                        bargaining = bargaining,
                        delivery = delivery
                    )

                    Toast.makeText(
                        requireContext(),
                        if (post.isListing) "Объявление обновлено" else "Публикация обновлена",
                        Toast.LENGTH_SHORT
                    ).show()

                    setLoading(false)
                    (activity as? MainActivity)?.showProfileTab(startGoods = post.isListing)
                }
            } catch (error: Exception) {
                setLoading(false)
                showError(FirebaseErrorMapper.message(error))
            }
        }
    }

    /** Цена из поля ввода: запятая → точка; null, если не число. */
    private fun parsePrice(): Double? {
        val raw = binding.etPrice.text?.toString()?.trim().orEmpty()
        if (raw.isEmpty()) return null
        return raw.replace(',', '.').toDoubleOrNull()
    }

    private fun validateTitle(title: String): Boolean {
        if (title.isBlank()) {
            binding.tilTitle.error = "Введите название"
            binding.etTitle.requestFocus()
            return false
        }
        if (title.length < 2) {
            binding.tilTitle.error = "Название должно содержать минимум 2 символа"
            binding.etTitle.requestFocus()
            return false
        }
        binding.tilTitle.error = null
        return true
    }

    private fun setLoading(loading: Boolean) {
        binding.progress.isVisible = loading
        binding.btnSave.isEnabled = !loading
        binding.btnAddImages.isEnabled = !loading

        binding.tilTitle.isEnabled = !loading
        binding.tilDescription.isEnabled = !loading
        binding.tilTags.isEnabled = !loading
        binding.tilComplexity.isEnabled = !loading
        binding.etTags.isEnabled = !loading
        binding.etComplexity.isEnabled = !loading
        binding.chipGroupTags.isEnabled = !loading

        binding.listingFields.isEnabled = !loading
        binding.tilPrice.isEnabled = !loading
        binding.tilPriceJustification.isEnabled = !loading
        binding.etPrice.isEnabled = !loading
        binding.etPriceJustification.isEnabled = !loading
        binding.cbBargaining.isEnabled = !loading
        binding.tilDelivery.isEnabled = !loading
        binding.etDelivery.isEnabled = !loading
    }

    private fun showError(message: String) {
        binding.tvError.text = message
        binding.tvError.isVisible = true
    }

    /** Показывает галочку у уже выбранных тегов и позволяет снять выбор повторным нажатием. */
    private inner class TagsAdapter(context: Context) : ArrayAdapter<String>(
        context,
        android.R.layout.simple_list_item_1,
        PostTags.ALL
    ) {
        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val view = super.getView(position, convertView, parent)
            val tag = getItem(position).orEmpty()
            (view as? TextView)?.text = if (tag in selectedTags) "✓ $tag" else tag
            return view
        }

        override fun getDropDownView(
            position: Int,
            convertView: View?,
            parent: ViewGroup
        ): View {
            return getView(position, convertView, parent)
        }
    }

    /** Галочки у уже выбранных способов доставки в выпадающем списке. */
    private inner class DeliveryAdapter(context: Context) : ArrayAdapter<String>(
        context,
        android.R.layout.simple_list_item_1,
        Post.DELIVERY_OPTIONS
    ) {
        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val view = super.getView(position, convertView, parent)
            val option = getItem(position).orEmpty()
            (view as? TextView)?.text =
                if (option in selectedDeliveries) "✓ $option" else option
            return view
        }

        override fun getDropDownView(
            position: Int,
            convertView: View?,
            parent: ViewGroup
        ): View {
            return getView(position, convertView, parent)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val ARG_POST_ID = "post_id"
        private const val ARG_TYPE = "type"
        private const val MAX_IMAGES = 5

        /**
         * @param postId редактируемая публикация; null — создание новой
         * @param type [Post.TYPE_POST] или [Post.TYPE_LISTING] — что создаём
         */
        fun newInstance(postId: String? = null, type: String = Post.TYPE_POST): CreateFragment {
            return CreateFragment().apply {
                arguments = Bundle().apply {
                    if (postId != null) putString(ARG_POST_ID, postId)
                    putString(ARG_TYPE, type)
                }
            }
        }
    }
}
