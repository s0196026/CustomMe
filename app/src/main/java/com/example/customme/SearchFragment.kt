package com.example.customme

import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.GridLayoutManager
import com.example.customme.databinding.FragmentSearchBinding
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Экран поиска: строка ввода, кнопка фильтров и сетка результатов.
 * Поиск идёт по названию, описанию и ярлыкам, фильтры — те же, что на главной.
 */
class SearchFragment : Fragment(R.layout.fragment_search) {

    private var _binding: FragmentSearchBinding? = null
    private val binding get() = _binding!!

    private lateinit var adapter: PostAdapter

    private var allPosts: List<Post> = emptyList()
    private var query: String = ""
    private var filter = PostFilter()

    /** id избранных публикаций текущего пользователя. */
    private var favoriteIds: Set<String> = emptySet()

    /** id объявлений в корзине текущего пользователя. */
    private var cartIds: Set<String> = emptySet()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentSearchBinding.bind(view)

        adapter = PostAdapter(
            showFilters = false,
            // В результатах поиска сложность не показываем.
            showComplexity = false,
            onPostClick = { post -> openPost(post) },
            onMenuClick = { post -> openPostMenu(post) },
            onFavoriteClick = { post -> toggleFavorite(post) },
            onCartClick = { post -> toggleCart(post) }
        )

        binding.rvResults.layoutManager = GridLayoutManager(requireContext(), 2)
        binding.rvResults.adapter = adapter

        binding.btnBack.setOnClickListener {
            parentFragmentManager.popBackStack()
        }

        binding.etSearch.doAfterTextChanged { text ->
            query = text?.toString()?.trim().orEmpty()
            render()
        }

        binding.btnFilters.setOnClickListener {
            PostFiltersDialog.show(this, filter) { newFilter ->
                filter = newFilter
                updateFiltersBadge()
                render()
            }
        }

        updateFiltersBadge()
        loadPosts()
    }

    private fun loadPosts() {
        binding.progress.isVisible = true

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                try {
                    // Результаты поиска тоже без публикаций заблокированных авторов.
                    combine(
                        PostRepository.observeFeed(),
                        UserRepository.observeBlockedIds(),
                        FavoritesRepository.observeFavoriteIds(),
                        CartRepository.observeCartIds()
                    ) { posts, blockedIds, favorites, cart ->
                        Triple(
                            posts.filter { post -> post.authorId !in blockedIds },
                            favorites,
                            cart
                        )
                    }.collect { (posts, favorites, cart) ->
                        if (_binding == null) return@collect

                        allPosts = posts
                        favoriteIds = favorites
                        cartIds = cart
                        binding.progress.isVisible = false
                        render()
                    }
                } catch (error: Exception) {
                    if (_binding != null) {
                        allPosts = emptyList()
                        binding.progress.isVisible = false

                        adapter.submitList(emptyList())
                        binding.tvEmpty.isVisible = true
                        binding.tvEmpty.text =
                            "не удалось загрузить публикации\n${FirebaseErrorMapper.message(error)}"
                    }
                }
            }
        }
    }

    private fun render() {
        if (_binding == null) return

        val found = filter.apply(searchIn(allPosts, query))
        adapter.setFavoriteIds(favoriteIds)
        adapter.setCartIds(cartIds)
        adapter.submitList(found)

        binding.tvEmpty.isVisible = found.isEmpty()
        binding.tvEmpty.text = when {
            query.isNotBlank() -> "по запросу «$query» ничего не найдено"
            filter.isActive -> "по выбранным фильтрам\nничего не найдено"
            else -> "ничего не найдено"
        }
    }

    private fun updateFiltersBadge() {
        if (_binding == null) return

        binding.tvFiltersBadge.isVisible = filter.activeCount > 0
        binding.tvFiltersBadge.text = filter.activeCount.toString()
    }

    private fun searchIn(posts: List<Post>, query: String): List<Post> {
        if (query.isBlank()) return posts

        val needle = query.lowercase()

        return posts.filter { post ->
            post.title.lowercase().contains(needle) ||
                post.description.lowercase().contains(needle) ||
                post.tags.any { tag -> tag.lowercase().contains(needle) }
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

    private fun openPostMenu(post: Post) {
        val isOwner = post.authorId == FirebaseAuth.getInstance().currentUser?.uid
        if (!isOwner) {
            openPost(post)
            return
        }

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
}
