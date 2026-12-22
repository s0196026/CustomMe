package com.example.customme

import android.graphics.Color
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
import androidx.recyclerview.widget.GridLayoutManager
import com.example.customme.databinding.FragmentProfileBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Профиль пользователя.
 *
 * Без аргументов открывает профиль текущего пользователя (вкладка «Профиль»).
 * С аргументами [ARG_USER_ID] и [ARG_USER_NAME] — профиль другого пользователя
 * (переход по имени автора из публикации).
 *
 * В чужом профиле скрыты личное меню и настройки, заголовок блока — «кастомизации»,
 * вместо меню показывается кнопка «написать» (открывает чат с автором).
 * В своём профиле иконка сообщений в панели открывает список чатов.
 */
class ProfileFragment : Fragment(R.layout.fragment_profile) {

    private var _binding: FragmentProfileBinding? = null
    private val binding get() = _binding!!

    private lateinit var adapter: PostAdapter

    /** uid владельца профиля; null — профиль текущего пользователя. */
    private var userId: String? = null

    /** Имя владельца профиля (подсказка; уточняется по его публикациям). */
    private var userName: String? = null

    /** Открыть сразу вкладку «товары» (после публикации объявления). */
    private var startWithGoods = false

    /** Владелец чужого профиля заблокирован текущим пользователем. */
    private var isBlocked = false

    /** id избранных публикаций текущего пользователя. */
    private var favoriteIds: Set<String> = emptySet()

    /** id объявлений в корзине текущего пользователя. */
    private var cartIds: Set<String> = emptySet()

    /** Все публикации владельца профиля (кастомизации + товары). */
    private var userPosts: List<Post> = emptyList()

    /** false — вкладка «кастомизации», true — вкладка «товары». */
    private var showGoods = false

    private val currentUid: String?
        get() = FirebaseAuth.getInstance().currentUser?.uid

    /** Профиль открыт для текущего пользователя — показываем личное меню. */
    private val isOwnProfile: Boolean
        get() = userId == null || userId == currentUid

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        userId = arguments?.getString(ARG_USER_ID)
        userName = arguments?.getString(ARG_USER_NAME)
        startWithGoods = arguments?.getBoolean(ARG_START_GOODS) == true
        showGoods = startWithGoods
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentProfileBinding.bind(view)

        setupHeader()
        setupPosts()

        val uid = userId ?: currentUid
        if (uid == null) {
            binding.tvEmpty.isVisible = true
            binding.tvEmpty.text = "вы не авторизованы"
        } else {
            loadUserPosts(uid)
        }
    }

    /** Шапка, личное меню и заголовок блока публикаций зависят от типа профиля. */
    private fun setupHeader() {
        // Кнопка «назад» нужна, только если профиль открыт не вкладкой,
        // а переходом из другой части приложения.
        binding.btnBack.isVisible = userId != null
        binding.btnBack.setOnClickListener {
            parentFragmentManager.popBackStack()
        }

        binding.menuProfile.isVisible = isOwnProfile

        // Панель меню перекрывает низ экрана — резервируем место под ней,
        // чтобы последний ряд публикаций не уходил под панель.
        binding.scrollContent.setPadding(
            0, 0, 0,
            if (isOwnProfile) (96 * resources.displayMetrics.density).toInt() else 0
        )

        // Заголовки блоков: кастомизации и товары (объявления).
        binding.tvTabCustoms.text = if (isOwnProfile) "ваши кастомизации" else "кастомизации"
        binding.tvTabGoods.text = if (isOwnProfile) "ваши товары" else "товары"

        binding.tvTabCustoms.setOnClickListener { selectGoodsTab(goods = false) }
        binding.tvTabGoods.setOnClickListener { selectGoodsTab(goods = true) }
        updateTabs()

        binding.tvUsername.text = displayUserName()
        // Кнопка «написать» — только в профиле другого пользователя.
        binding.btnWrite.isVisible = !isOwnProfile
        binding.btnWrite.setOnClickListener { openChatWithUser() }

        // Меню «...» (блокировка) — тоже только в профиле другого пользователя.
        binding.btnMore.isVisible = !isOwnProfile
        binding.btnMore.setOnClickListener { showBlockMenu() }

        if (!isOwnProfile) {
            observeBlockState()
        }

        if (isOwnProfile) {
            binding.btnMessages.setOnClickListener {
                (activity as? MainActivity)?.openFragment(
                    ChatsFragment(),
                    addToBackStack = true
                )
            }
            // Сердечко в меню — раздел «Избранное».
            binding.btnBoxes.setOnClickListener {
                (activity as? MainActivity)?.openFragment(
                    FavoritesFragment(),
                    addToBackStack = true
                )
            }
            binding.btnNotifications.setOnClickListener {
                (activity as? MainActivity)?.openFragment(
                    NotificationsFragment(),
                    addToBackStack = true
                )
            }
            binding.btnCart.setOnClickListener {
                (activity as? MainActivity)?.openFragment(
                    CartFragment(),
                    addToBackStack = true
                )
            }
            binding.btnSettings.setOnClickListener {
                (activity as? MainActivity)?.openFragment(
                    SettingsFragment(),
                    addToBackStack = true
                )
            }
        }
    }

    private fun setupPosts() {
        adapter = PostAdapter(
            showFilters = false,
            onPostClick = { post -> openPost(post) },
            // Удалять/редактировать можно только свои публикации.
            onMenuClick = { post ->
                if (isOwnProfile) openPostMenu(post) else openPost(post)
            },
            onFavoriteClick = { post -> toggleFavorite(post) },
            onCartClick = { post -> toggleCart(post) }
        )

        binding.profileRecycler.layoutManager = GridLayoutManager(requireContext(), 2)
        binding.profileRecycler.adapter = adapter

        renderTab()
    }

    /** Переключает вкладку «кастомизации» / «товары». */
    private fun selectGoodsTab(goods: Boolean) {
        if (showGoods == goods) return

        showGoods = goods
        updateTabs()
        renderTab()
    }

    /** Выделение активной вкладки: чёрный текст у выбранной, серый — у остальной. */
    private fun updateTabs() {
        if (_binding == null) return

        val selectedColor = ContextCompat.getColor(requireContext(), R.color.black)
        val mutedColor = Color.parseColor("#999999")

        binding.tvTabCustoms.setTextColor(if (showGoods) mutedColor else selectedColor)
        binding.tvTabGoods.setTextColor(if (showGoods) selectedColor else mutedColor)
    }

    /** Показывает активную вкладку: публикации или объявления владельца. */
    private fun renderTab() {
        if (_binding == null) return

        val visible = userPosts.filter { post -> post.isListing == showGoods }
        adapter.submitList(visible)
        binding.tvEmpty.isVisible = visible.isEmpty()

        binding.tvEmpty.text = when {
            isOwnProfile && showGoods -> "у вас пока нет товаров"
            isOwnProfile -> "у вас пока нет публикаций"
            showGoods -> "у пользователя пока нет товаров"
            else -> "у пользователя пока нет публикаций"
        }
    }

    /** Имя для шапки: аргумент → данные аккаунта (для своего) → имя из публикаций. */
    private fun displayUserName(): String {
        userName?.takeIf { it.isNotBlank() }?.let { return it }

        if (isOwnProfile) {
            val user = FirebaseAuth.getInstance().currentUser
            return user?.displayName?.takeIf { it.isNotBlank() }
                ?: user?.email?.substringBefore("@")
                ?: "гость"
        }

        return "пользователь"
    }

    private fun loadUserPosts(uid: String) {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                try {
                    combine(
                        PostRepository.observeUserPosts(uid),
                        FavoritesRepository.observeFavoriteIds(),
                        CartRepository.observeCartIds()
                    ) { posts, favorites, cart -> Triple(posts, favorites, cart) }
                        .collect { (posts, favorites, cart) ->
                            if (_binding == null) return@collect

                            favoriteIds = favorites
                            cartIds = cart
                            adapter.setFavoriteIds(favorites)
                            adapter.setCartIds(cart)

                            userPosts = posts
                            renderTab()

                            // Для чужого профиля имя могло прийти только из публикаций.
                            if (!isOwnProfile && userName.isNullOrBlank()) {
                                userName = posts.firstOrNull { post ->
                                    post.authorName.isNotBlank()
                                }?.authorName

                                userName?.let { name -> binding.tvUsername.text = name }
                            }
                        }
                } catch (error: Exception) {
                    if (_binding != null) {
                        userPosts = emptyList()
                        adapter.submitList(emptyList())
                        binding.tvEmpty.isVisible = true
                        binding.tvEmpty.text = FirebaseErrorMapper.message(error)
                    }
                }
            }
        }
    }

    private fun openPost(post: Post) {
        (activity as? MainActivity)?.openFragment(
            PostDetailFragment.newInstance(post.id),
            addToBackStack = true
        )
    }

    /** Добавляет/убирает публикацию в избранном (сердечко на карточке). */
    private fun toggleFavorite(post: Post) {
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                FavoritesRepository.setFavorite(
                    post.id,
                    favorite = post.id !in favoriteIds
                )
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

    /** Кладёт/убирает объявление в корзине (иконка корзины на карточке). */
    private fun toggleCart(post: Post) {
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                CartRepository.setInCart(post.id, inCart = post.id !in cartIds)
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

    /** Находит (или создаёт) чат с владельцем профиля и открывает переписку. */
    private fun openChatWithUser() {
        val otherUid = userId ?: return
        if (otherUid == currentUid) return

        binding.btnWrite.isEnabled = false

        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val chatId = ChatRepository.getOrCreateChat(otherUid, userName)

                if (_binding == null) return@launch
                binding.btnWrite.isEnabled = true

                (activity as? MainActivity)?.openFragment(
                    ChatFragment.newInstance(chatId, displayUserName()),
                    addToBackStack = true
                )
            } catch (error: Exception) {
                if (_binding != null) {
                    binding.btnWrite.isEnabled = true
                    Toast.makeText(
                        requireContext(),
                        FirebaseErrorMapper.message(error),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    // --- Блокировка пользователя ---

    /** Следит за состоянием блокировки владельца профиля (живое обновление). */
    private fun observeBlockState() {
        val targetUid = userId ?: return

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    try {
                        UserRepository.observeBlocked().collect { blocked ->
                            if (_binding == null) return@collect

                            isBlocked = blocked.any { it.uid == targetUid }

                            // Заблокированному нельзя писать — прячем кнопку.
                            binding.btnWrite.isVisible = !isBlocked
                        }
                        delay(RETRY_DELAY_MS)
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        Log.w(TAG, "Слушатель блокировок оборвался", error)
                        delay(RETRY_DELAY_MS)
                    }
                }
            }
        }
    }

    /** Меню чужого профиля: заблокировать (или разблокировать, если уже заблокирован). */
    private fun showBlockMenu() {
        val targetUid = userId ?: return
        val targetName = userName?.takeIf { it.isNotBlank() }
            ?: binding.tvUsername.text?.toString()?.takeIf { it.isNotBlank() }
            ?: "пользователь"

        val item = if (isBlocked) "разблокировать пользователя" else "заблокировать пользователя"

        MaterialAlertDialogBuilder(requireContext())
            .setTitle(targetName)
            .setItems(arrayOf(item)) { _, _ ->
                if (isBlocked) {
                    unblockUser(targetUid, targetName)
                } else {
                    confirmBlock(targetUid, targetName)
                }
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    private fun confirmBlock(targetUid: String, targetName: String) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Заблокировать пользователя?")
            .setMessage(
                "Публикации «$targetName» исчезнут из вашей ленты и поиска, " +
                    "а кнопка «написать» перестанет работать. " +
                    "Снять блокировку можно здесь же или в настройках."
            )
            .setNegativeButton("Отмена", null)
            .setPositiveButton("Заблокировать") { _, _ -> blockUser(targetUid, targetName) }
            .show()
    }

    private fun blockUser(targetUid: String, targetName: String) {
        if (!isAdded) return

        viewLifecycleOwner.lifecycleScope.launch {
            try {
                UserRepository.block(targetUid, targetName)

                if (_binding != null) {
                    Toast.makeText(
                        requireContext(),
                        "пользователь «$targetName» заблокирован",
                        Toast.LENGTH_SHORT
                    ).show()
                }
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

    private fun unblockUser(targetUid: String, targetName: String) {
        if (!isAdded) return

        viewLifecycleOwner.lifecycleScope.launch {
            try {
                UserRepository.unblock(targetUid)

                if (_binding != null) {
                    Toast.makeText(
                        requireContext(),
                        "пользователь «$targetName» разблокирован",
                        Toast.LENGTH_SHORT
                    ).show()
                }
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

    private fun openPostMenu(post: Post) {
        PostActions.showOwnerMenu(this, post, onEdit = {
            (activity as? MainActivity)?.openFragment(
                CreateFragment.newInstance(post.id),
                addToBackStack = true
            )
        })
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val TAG = "ProfileFragment"
        private const val RETRY_DELAY_MS = 3_000L

        private const val ARG_USER_ID = "user_id"
        private const val ARG_USER_NAME = "user_name"
        private const val ARG_START_GOODS = "start_goods"

        /** Профиль текущего пользователя (вкладка «Профиль»).
         *  @param startGoods открыть сразу вкладку «товары».
         */
        fun newInstance(startGoods: Boolean = false): ProfileFragment {
            return ProfileFragment().apply {
                if (startGoods) {
                    arguments = Bundle().apply { putBoolean(ARG_START_GOODS, true) }
                }
            }
        }

        /** Профиль другого пользователя; [userName] — имя автора публикации. */
        fun newInstance(userId: String, userName: String?): ProfileFragment {
            return ProfileFragment().apply {
                arguments = Bundle().apply {
                    putString(ARG_USER_ID, userId)
                    putString(ARG_USER_NAME, userName)
                }
            }
        }
    }
}
