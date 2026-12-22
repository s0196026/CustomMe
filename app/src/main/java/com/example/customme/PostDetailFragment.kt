package com.example.customme

import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.viewpager2.widget.ViewPager2
import com.example.customme.databinding.FragmentPostDetailBinding
import com.google.android.material.chip.Chip
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class PostDetailFragment : Fragment(R.layout.fragment_post_detail) {

    private var _binding: FragmentPostDetailBinding? = null
    private val binding get() = _binding!!

    private var postId: String? = null
    private var post: Post? = null

    /** id объявлений в корзине — для кнопки «добавить в корзину». */
    private var cartIds: Set<String> = emptySet()

    /** Заблокированные текущим пользователем — фильтрация комментариев (Д-3). */
    private var blockedIds: Set<String> = emptySet()

    /**
     * Заблокирован ли автор публикации в любую сторону — тогда ввод
     * комментариев закрыт (Д-3).
     */
    private var commentsBlocked = false

    /**
     * id комментария, на который пришли из уведомления: после первой
     * отрисовки списка подсвечиваем его и прокручиваем к нему.
     */
    private var anchorCommentId: String? = null

    private var commentsAdapter: CommentsAdapter? = null

    /** Комментарии, пришедшие от слушателя Firestore. */
    private var serverComments: List<Comment> = emptyList()

    /**
     * Отправленные с этого экрана, но ещё не подтверждённые слушателем —
     * показываем сразу после отправки (дедупликация по id, как в чате).
     */
    private val pendingComments = mutableListOf<Comment>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        postId = arguments?.getString(ARG_POST_ID)
        anchorCommentId = arguments?.getString(ARG_COMMENT_ID)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentPostDetailBinding.bind(view)

        binding.btnBack.setOnClickListener {
            parentFragmentManager.popBackStack()
        }

        // Меню «⋮» в шапке: редактирование и удаление своей публикации.
        binding.btnMore.setOnClickListener { openPostMenu() }

        // По имени автора переходим на его профиль.
        binding.tvAuthor.setOnClickListener { openAuthorProfile() }

        // У объявления: кнопка корзины в блоке цены.
        binding.btnAddToCart.setOnClickListener { toggleCart() }

        binding.imagesPager.registerOnPageChangeCallback(
            object : ViewPager2.OnPageChangeCallback() {
                override fun onPageSelected(position: Int) {
                    val count = binding.imagesPager.adapter?.itemCount ?: 0
                    if (count > 1) {
                        binding.tvImageCounter.text = "${position + 1}/$count"
                    }
                }
            }
        )

        setupComments()
        observeCart()
        observeBlocked()
    }

    /**
     * Следит за списком заблокированных: комментарии заблокированных
     * исчезают из списка живьём (Д-3).
     */
    private fun observeBlocked() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                try {
                    UserRepository.observeBlockedIds().collect { ids ->
                        blockedIds = ids
                        if (_binding != null) renderComments(serverComments)
                    }
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    Log.w(TAG, "Слушатель блокировок оборвался", error)
                }
            }
        }
    }

    /** Следит за корзиной — обновляет текст кнопки у объявления. */
    private fun observeCart() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                try {
                    CartRepository.observeCartIds().collect { ids ->
                        cartIds = ids
                        if (_binding != null) updateCartButton()
                    }
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    Log.w(TAG, "Слушатель корзины оборвался", error)
                }
            }
        }
    }

    /** Кладёт/убирает объявление в корзине по кнопке в блоке цены. */
    private fun toggleCart() {
        val currentPost = post ?: return

        // Свой товар в корзину не кладём (Д-4).
        val uid = FirebaseAuth.getInstance().currentUser?.uid
        if (currentPost.authorId == uid) return

        viewLifecycleOwner.lifecycleScope.launch {
            try {
                CartRepository.setInCart(currentPost.id, inCart = currentPost.id !in cartIds)
            } catch (error: Exception) {
                if (_binding != null) {
                    Toast.makeText(
                        requireContext(),
                        FirebaseErrorMapper.message(error),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    /** Текст кнопки корзины: «добавить в корзину» / «убрать из корзины». */
    private fun updateCartButton() {
        val currentPost = post ?: return
        if (_binding == null || !currentPost.isListing) return

        val inCart = currentPost.id in cartIds
        binding.btnAddToCart.text =
            if (inCart) "убрать из корзины" else "добавить в корзину"
    }

    override fun onResume() {
        super.onResume()
        if (_binding != null) {
            loadPost()
        }
    }

    private fun loadPost() {
        val id = postId ?: run {
            showError("Публикация не найдена")
            return
        }

        binding.tvError.isVisible = false
        binding.btnMore.isVisible = false
        setLoading(true)

        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val loadedPost = PostRepository.getPost(id)
                    ?: throw IllegalStateException("Публикация не найдена")

                post = loadedPost

                // Блокировка с автором в любую сторону закрывает
                // ввод комментариев (Д-3).
                commentsBlocked =
                    UserRepository.isBlockedBetween(loadedPost.authorId)

                bindPost(loadedPost)

                val isOwner = loadedPost.authorId ==
                    FirebaseAuth.getInstance().currentUser?.uid
                // Управлять публикацией может только её владелец.
                binding.btnMore.isVisible = isOwner

                setLoading(false)
            } catch (error: Exception) {
                setLoading(false)
                showError(FirebaseErrorMapper.message(error))
            }
        }
    }

    private fun bindPost(post: Post) {
        binding.tvPostTitle.text = post.title

        binding.tvAuthor.text = "автор: ${
            post.authorName.takeIf { it.isNotBlank() } ?: "пользователь"
        }"

        if (post.createdAt > 0L) {
            val formatter = SimpleDateFormat("dd.MM.yyyy", Locale.getDefault())
            binding.tvDate.text = formatter.format(Date(post.createdAt))
            binding.tvDate.isVisible = true
        } else {
            binding.tvDate.isVisible = false
        }

        bindListing(post)

        val stars = PostComplexity.normalize(post.complexity)
        if (stars.isNotBlank()) {
            binding.tvComplexity.text = stars
            binding.tvComplexity.contentDescription = "сложность: $stars"
            binding.tvComplexity.isVisible = true
            // Нажатие на сложность — список всех публикаций с такой сложностью.
            binding.tvComplexity.setOnClickListener { openComplexityPosts(stars) }
        } else {
            binding.tvComplexity.isVisible = false
            binding.tvComplexity.setOnClickListener(null)
        }

        renderTags(post)

        if (post.description.isNotBlank()) {
            binding.tvDescription.text = post.description
            binding.tvDescription.isVisible = true
        } else {
            binding.tvDescription.isVisible = false
        }

        binding.imagesContainer.isVisible = post.imageUrls.isNotEmpty()
        binding.tvImageCounter.isVisible = post.imageUrls.size > 1
        binding.tvImageCounter.text = "1/${post.imageUrls.size}"

        if (post.imageUrls.isNotEmpty()) {
            binding.imagesPager.adapter = PostCarouselAdapter(post.imageUrls)
            binding.imagesPager.setCurrentItem(0, false)
        }
    }

    /**
     * Блок объявления: заголовок шапки, цена, обоснование, торг, доставка,
     * кнопка корзины; комментарии у объявлений скрываются полностью.
     */
    private fun bindListing(post: Post) {
        val isListing = post.isListing

        binding.tvHeaderTitle.text = if (isListing) "объявление" else "публикация"

        binding.tvPrice.isVisible = isListing && post.priceLabel != null
        binding.tvPrice.text = post.priceLabel

        binding.tvPriceJustification.isVisible =
            isListing && post.priceJustification.isNotBlank()
        binding.tvPriceJustification.text = post.priceJustification

        binding.tvBargaining.isVisible = isListing && post.bargaining

        binding.tvDelivery.isVisible = isListing && post.delivery.isNotEmpty()
        binding.tvDelivery.text = "доставка: ${post.deliveryLabel}"

        // У объявлений комментариев нет — прячем блок целиком;
        // блок ввода закрыт и при блокировке с автором (Д-3).
        binding.commentsDivider.isVisible = !isListing
        binding.tvCommentsTitle.isVisible = !isListing
        binding.commentInputDivider.isVisible = !isListing && !commentsBlocked
        binding.commentInput.isVisible = !isListing && !commentsBlocked

        // Свой товар нельзя положить в корзину (Д-4).
        val uid = FirebaseAuth.getInstance().currentUser?.uid
        binding.btnAddToCart.isVisible =
            isListing && post.authorId != uid
        updateCartButton()

        if (isListing) {
            // У публикаций эти два view управляет renderComments.
            binding.rvComments.isVisible = false
            binding.tvCommentsEmpty.isVisible = false
        }
    }

    /**
     * Ярлыки публикации: каждый тег — отдельный чип; нажатие открывает
     * список всех публикаций с этим ярлыком.
     */
    private fun renderTags(post: Post) {
        binding.chipGroupTags.removeAllViews()

        if (post.tags.isEmpty()) {
            binding.chipGroupTags.isVisible = false
            return
        }

        post.tags.forEach { tag ->
            val chip = Chip(requireContext()).apply {
                text = "#$tag"
                isCheckable = false
                chipStrokeWidth = 0f
                setChipBackgroundColorResource(R.color.green_primary)
                setTextColor(ContextCompat.getColor(context, R.color.text_primary))
                setOnClickListener { openTagPosts(tag) }
            }
            binding.chipGroupTags.addView(chip)
        }

        binding.chipGroupTags.isVisible = true
    }

    /** Открывает список всех публикаций с этим ярлыком. */
    private fun openTagPosts(tag: String) {
        (activity as? MainActivity)?.openFragment(
            FilteredPostsFragment.newInstance(tag = tag),
            addToBackStack = true
        )
    }

    /** Открывает список всех публикаций с этой сложностью. */
    private fun openComplexityPosts(complexity: String) {
        (activity as? MainActivity)?.openFragment(
            FilteredPostsFragment.newInstance(complexity = complexity),
            addToBackStack = true
        )
    }

    /** Меню «⋮»: редактирование и удаление своей публикации. */
    private fun openPostMenu() {
        val currentPost = post ?: return

        PostActions.showOwnerMenu(
            this,
            currentPost,
            onEdit = {
                (activity as? MainActivity)?.openFragment(
                    CreateFragment.newInstance(currentPost.id),
                    addToBackStack = true
                )
            },
            // После удаления возвращаемся назад — публикации больше нет.
            onDelete = { parentFragmentManager.popBackStack() }
        )
    }

    /** Переход на профиль автора публикации. */
    private fun openAuthorProfile() {
        val currentPost = post ?: return
        if (currentPost.authorId.isBlank()) return

        (activity as? MainActivity)?.openFragment(
            ProfileFragment.newInstance(currentPost.authorId, currentPost.authorName),
            addToBackStack = true
        )
    }

    /** Переход на профиль автора комментария по нажатию на его имя. */
    private fun openCommentAuthorProfile(comment: Comment) {
        if (comment.authorId.isBlank()) return

        (activity as? MainActivity)?.openFragment(
            ProfileFragment.newInstance(comment.authorId, comment.authorName),
            addToBackStack = true
        )
    }

    // --- Комментарии ---

    private fun setupComments() {
        val adapter = CommentsAdapter { comment ->
            openCommentAuthorProfile(comment)
        }
        commentsAdapter = adapter

        binding.rvComments.layoutManager = LinearLayoutManager(requireContext())
        binding.rvComments.adapter = adapter

        binding.btnSendComment.setOnClickListener { sendComment() }

        val id = postId
        if (id != null) {
            loadComments(id)
        }
    }

    private fun loadComments(postId: String) {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                // Переподключение слушателя при обрыве — чтобы новые комментарии
                // появлялись вживую, а не только после повторного открытия.
                while (true) {
                    try {
                        CommentRepository.observeComments(postId).collect { comments ->
                            renderComments(comments)
                        }
                        delay(RETRY_DELAY_MS)
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        Log.w(TAG, "Слушатель комментариев оборвался", error)

                        if (_binding != null && commentsAdapter?.itemCount == 0 &&
                            post?.isListing != true
                        ) {
                            binding.tvCommentsEmpty.isVisible = true
                            binding.tvCommentsEmpty.text =
                                "не удалось загрузить комментарии\n${FirebaseErrorMapper.message(error)}"
                        }

                        delay(RETRY_DELAY_MS)
                    }
                }
            }
        }
    }

    /** Единая точка отрисовки: серверные комментарии + отправленные локально. */
    private fun renderComments(comments: List<Comment>) {
        val adapter = commentsAdapter ?: return
        if (_binding == null) return

        // У объявлений комментариев нет — блок скрыт, ничего не трогаем.
        if (post?.isListing == true) return

        serverComments = comments

        // Сервер подтвердил отправленный — убираем его из «ожидаемых».
        pendingComments.removeAll { pending ->
            comments.any { it.id == pending.id }
        }

        // Комментарии заблокированных не показываем (Д-3).
        val visible = (comments + pendingComments)
            .filter { comment -> comment.authorId !in blockedIds }
        adapter.submitList(visible)

        binding.tvCommentsTitle.text = if (visible.isEmpty()) {
            "комментарии"
        } else {
            "комментарии (${visible.size})"
        }

        binding.rvComments.isVisible = visible.isNotEmpty()
        binding.tvCommentsEmpty.isVisible = visible.isEmpty()

        if (visible.isEmpty()) {
            binding.tvCommentsEmpty.text = "комментариев пока нет"
        }

        // Пришли из уведомления — подсвечиваем и показываем нужный комментарий.
        scrollToAnchor(visible)
    }

    /**
     * Прокручивает к комментарию, на который открыли публикацию из уведомления,
     * и подсвечивает его. Якорь тратится один раз — дальше пользователь
     * листает экран сам.
     */
    private fun scrollToAnchor(visible: List<Comment>) {
        val anchor = anchorCommentId ?: return
        val index = visible.indexOfFirst { comment -> comment.id == anchor }
        if (index < 0) return

        anchorCommentId = null
        commentsAdapter?.highlightedId = anchor

        val rvComments = binding.rvComments

        // Холдер появится после прокладки списка — ждём следующий кадр.
        rvComments.post {
            if (_binding == null) return@post
            rvComments.scrollToPosition(index)
            rvComments.post {
                // За время ожидания view могла уже уничтожиться.
                if (_binding == null) return@post

                val itemView = rvComments.findViewHolderForAdapterPosition(index)?.itemView
                    ?: return@post

                // Координаты в окнах: так прокрутка не зависит от вложенности
                // (RecyclerView внутри NestedScrollView).
                val itemLocation = IntArray(2)
                itemView.getLocationInWindow(itemLocation)
                val scrollLocation = IntArray(2)
                binding.scrollContent.getLocationInWindow(scrollLocation)

                val offsetPx =
                    (ANCHOR_SCROLL_OFFSET_DP * resources.displayMetrics.density).toInt()
                val targetY = binding.scrollContent.scrollY +
                    (itemLocation[1] - scrollLocation[1]) -
                    offsetPx

                binding.scrollContent.smoothScrollTo(0, targetY.coerceAtLeast(0))
            }
        }
    }

    private fun sendComment() {
        val id = postId ?: return
        if (commentsBlocked) return
        val text = binding.etComment.text?.toString().orEmpty().trim()
        if (text.isEmpty()) return

        binding.btnSendComment.isEnabled = false

        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val comment = CommentRepository.addComment(id, text)

                // Показываем комментарий сразу, не дожидаясь слушателя.
                pendingComments.add(comment)

                if (_binding != null) {
                    binding.etComment.setText("")
                    renderComments(serverComments)

                    // Прокручиваем к свежему комментарию.
                    binding.scrollContent.post {
                        _binding?.scrollContent?.fullScroll(View.FOCUS_DOWN)
                    }
                }
            } catch (error: Exception) {
                if (_binding != null) {
                    Toast.makeText(
                        requireContext(),
                        FirebaseErrorMapper.message(error),
                        Toast.LENGTH_LONG
                    ).show()
                }
            } finally {
                if (_binding != null) {
                    binding.btnSendComment.isEnabled = true
                }
            }
        }
    }

    private fun setLoading(loading: Boolean) {
        binding.progress.isVisible = loading
        binding.btnMore.isEnabled = !loading
    }

    private fun showError(message: String) {
        binding.tvError.text = message
        binding.tvError.isVisible = true
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val TAG = "PostDetailFragment"
        private const val RETRY_DELAY_MS = 3_000L

        private const val ARG_POST_ID = "post_id"
        private const val ARG_COMMENT_ID = "comment_id"

        /** На сколько пикселей выше края экрана показывать комментарий-якорь. */
        private const val ANCHOR_SCROLL_OFFSET_DP = 96f

        /**
         * @param commentId id комментария для подсветки и прокрутки —
         * заполняется при открытии публикации из уведомления.
         */
        fun newInstance(postId: String, commentId: String? = null): PostDetailFragment {
            return PostDetailFragment().apply {
                arguments = Bundle().apply {
                    putString(ARG_POST_ID, postId)
                    if (commentId != null) {
                        putString(ARG_COMMENT_ID, commentId)
                    }
                }
            }
        }
    }
}
