package com.example.customme

import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.GridLayoutManager
import com.example.customme.databinding.FragmentProfileBinding
import com.google.firebase.auth.FirebaseAuth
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

    private val currentUid: String?
        get() = FirebaseAuth.getInstance().currentUser?.uid

    /** Профиль открыт для текущего пользователя — показываем личное меню. */
    private val isOwnProfile: Boolean
        get() = userId == null || userId == currentUid

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        userId = arguments?.getString(ARG_USER_ID)
        userName = arguments?.getString(ARG_USER_NAME)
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

        binding.tvPostsTitle.text = if (isOwnProfile) {
            "ваши кастомизации"
        } else {
            "кастомизации"
        }

        binding.tvUsername.text = displayUserName()

        // Кнопка «написать» — только в профиле другого пользователя.
        binding.btnWrite.isVisible = !isOwnProfile
        binding.btnWrite.setOnClickListener { openChatWithUser() }

        if (isOwnProfile) {
            binding.btnMessages.setOnClickListener {
                (activity as? MainActivity)?.openFragment(
                    ChatsFragment(),
                    addToBackStack = true
                )
            }
            binding.btnBoxes.setOnClickListener { showComingSoon("Ящики") }
            binding.btnNotifications.setOnClickListener { showComingSoon("Уведомления") }
            binding.btnCart.setOnClickListener { showComingSoon("Корзина") }
            binding.btnSettings.setOnClickListener { ProfileSettings.showLogoutDialog(this) }
        }
    }

    private fun setupPosts() {
        adapter = PostAdapter(
            showFilters = false,
            onPostClick = { post -> openPost(post) },
            // Удалять/редактировать можно только свои публикации.
            onMenuClick = { post ->
                if (isOwnProfile) openPostMenu(post) else openPost(post)
            }
        )

        binding.profileRecycler.layoutManager = GridLayoutManager(requireContext(), 2)
        binding.profileRecycler.adapter = adapter

        binding.tvEmpty.text = if (isOwnProfile) {
            "у вас пока нет публикаций"
        } else {
            "у пользователя пока нет публикаций"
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
                    PostRepository.observeUserPosts(uid).collect { posts ->
                        if (_binding == null) return@collect

                        adapter.submitList(posts)
                        binding.tvEmpty.isVisible = posts.isEmpty()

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

    private fun openPostMenu(post: Post) {
        PostActions.showOwnerMenu(this, post, onEdit = {
            (activity as? MainActivity)?.openFragment(
                CreateFragment.newInstance(post.id),
                addToBackStack = true
            )
        })
    }

    private fun showComingSoon(section: String) {
        Toast.makeText(requireContext(), "$section: раздел в разработке", Toast.LENGTH_SHORT).show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val ARG_USER_ID = "user_id"
        private const val ARG_USER_NAME = "user_name"

        /** Профиль текущего пользователя (вкладка «Профиль»). */
        fun newInstance(): ProfileFragment = ProfileFragment()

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
