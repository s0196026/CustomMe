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
import com.example.customme.databinding.FragmentFavoritesBinding
import kotlinx.coroutines.launch

/**
 * Экран «Избранное» (сердечко в панели меню профиля).
 *
 * Показывает публикации, отмеченные сердечком; на этом экране
 * и панель меню, и сердечки у публикаций показаны залитыми.
 * Сердечко публикации здесь же убирает её из избранного.
 */
class FavoritesFragment : Fragment(R.layout.fragment_favorites) {

    private var _binding: FragmentFavoritesBinding? = null
    private val binding get() = _binding!!

    private lateinit var adapter: PostAdapter

    /** Текущие id избранного — для быстрого переключения без ожидания слушателя. */
    private var favoriteIds: Set<String> = emptySet()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentFavoritesBinding.bind(view)

        binding.btnBack.setOnClickListener {
            parentFragmentManager.popBackStack()
        }

        setupMenu()
        setupPosts()
        loadFavorites()
    }

    /** Панель меню: сердечко активно (залито), остальные пункты — как в профиле. */
    private fun setupMenu() {
        binding.btnMessages.setOnClickListener {
            (activity as? MainActivity)?.openFragment(
                ChatsFragment(),
                addToBackStack = true
            )
        }

        // Уже на экране избранного — повторное нажатие ничего не делает.
        binding.btnFavorites.setOnClickListener { }

        binding.btnNotifications.setOnClickListener {
            (activity as? MainActivity)?.openFragment(
                NotificationsFragment(),
                addToBackStack = true
            )
        }
        binding.btnCart.setOnClickListener { showComingSoon("Корзина") }

        binding.btnSettings.setOnClickListener {
            (activity as? MainActivity)?.openFragment(
                SettingsFragment(),
                addToBackStack = true
            )
        }
    }

    private fun setupPosts() {
        adapter = PostAdapter(
            showFilters = false,
            onPostClick = { post -> openPost(post) },
            onMenuClick = { post -> openPost(post) },
            // Сердечко здесь убирает публикацию из избранного.
            onFavoriteClick = { post -> toggleFavorite(post) }
        )

        binding.rvFavorites.layoutManager = GridLayoutManager(requireContext(), 2)
        binding.rvFavorites.adapter = adapter
    }

    private fun loadFavorites() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                try {
                    FavoritesRepository.observeFavoriteIds().collect { ids ->
                        if (_binding == null) return@collect

                        favoriteIds = ids
                        adapter.setFavoriteIds(ids)

                        if (ids.isEmpty()) {
                            adapter.submitList(emptyList())
                            binding.tvEmpty.isVisible = true
                            return@collect
                        }

                        // Залитые сердечки у всех публикаций на этом экране.
                        val posts = PostRepository.getPostsByIds(ids)
                        if (_binding == null) return@collect

                        adapter.submitList(posts)
                        binding.tvEmpty.isVisible = posts.isEmpty()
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

    /** Убирает публикацию из избранного — она исчезнет из списка живьём. */
    private fun toggleFavorite(post: Post) {
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                FavoritesRepository.setFavorite(post.id, favorite = false)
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

    private fun openPost(post: Post) {
        (activity as? MainActivity)?.openFragment(
            PostDetailFragment.newInstance(post.id),
            addToBackStack = true
        )
    }

    private fun showComingSoon(section: String) {
        Toast.makeText(requireContext(), "$section: раздел в разработке", Toast.LENGTH_SHORT).show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
