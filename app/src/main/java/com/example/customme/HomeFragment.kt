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
import com.example.customme.databinding.FragmentHomeBinding
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class HomeFragment : Fragment(R.layout.fragment_home) {

    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!

    private lateinit var adapter: PostAdapter

    /** Все публикации из Firestore. */
    private var allPosts: List<Post> = emptyList()

    /** id избранных публикаций текущего пользователя. */
    private var favoriteIds: Set<String> = emptySet()

    /** id объявлений в корзине текущего пользователя. */
    private var cartIds: Set<String> = emptySet()

    /** Текущие фильтры ленты. */
    private var filter = PostFilter()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentHomeBinding.bind(view)

        adapter = PostAdapter(
            showFilters = true,
            // В ленте сложность не показываем.
            showComplexity = false,
            onPostClick = { post -> openPost(post) },
            onMenuClick = { post -> openPostMenu(post) },
            onFiltersClick = { openFilters() },
            onDropOffPointsClick = { openDropOffPoints() },
            onFavoriteClick = { post -> toggleFavorite(post) },
            onCartClick = { post -> toggleCart(post) }
        )

        val layoutManager = GridLayoutManager(requireContext(), 2)
        layoutManager.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
            override fun getSpanSize(position: Int): Int {
                return if (position == 0) 2 else 1
            }
        }

        binding.recyclerView.layoutManager = layoutManager
        binding.recyclerView.adapter = adapter
        binding.recyclerView.setPadding(0, 0, 0, 0)

        binding.etSearchHome.setOnClickListener { openSearch() }
        binding.btnSearchHome.setOnClickListener { openSearch() }

        loadPosts()
    }

    /** Открывает экран поиска с фильтрацией. */
    private fun openSearch() {
        (activity as? MainActivity)?.openFragment(
            SearchFragment(),
            addToBackStack = true
        )
    }

    /** Открывает карту пунктов приёма вторсырья. */
    private fun openDropOffPoints() {
        (activity as? MainActivity)?.openFragment(
            MapFragment(),
            addToBackStack = true
        )
    }

    private fun loadPosts() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                try {
                    // Лента + список блокировок: публикации заблокированных
                    // авторов не показываем (обновляется живьём при блокировке).
                    // + избранное и корзина — для заливки сердечек и иконок корзины.
                    combine(
                        PostRepository.observeFeed(),
                        UserRepository.observeBlockedIds(),
                        FavoritesRepository.observeFavoriteIds(),
                        CartRepository.observeCartIds()
                    ) { posts, blockedIds, favoriteIds, cartIds ->
                        posts.filter { post -> post.authorId !in blockedIds } to
                            (favoriteIds to cartIds)
                    }.collect { (posts, states) ->
                        if (_binding == null) return@collect

                        val (favorites, cart) = states
                        allPosts = posts
                        favoriteIds = favorites
                        cartIds = cart
                        render()
                    }
                } catch (error: Exception) {
                    if (_binding != null) {
                        allPosts = emptyList()
                        render()

                        binding.tvEmpty.text =
                            "не удалось загрузить публикации\n${FirebaseErrorMapper.message(error)}"
                    }
                }
            }
        }
    }

    /** Показывает ленту с учётом выбранных фильтров. */
    private fun render() {
        if (_binding == null) return

        binding.progress.isVisible = false

        val visiblePosts = filter.apply(allPosts)
        adapter.setFavoriteIds(favoriteIds)
        adapter.setCartIds(cartIds)
        adapter.submitList(visiblePosts)
        adapter.setFiltersCount(filter.activeCount)

        binding.tvEmpty.isVisible = visiblePosts.isEmpty()
        binding.tvEmpty.text = if (filter.isActive) {
            "по выбранным фильтрам\nничего не найдено"
        } else {
            "пока нет публикаций\nстаньте первым!"
        }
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

    private fun openFilters() {
        PostFiltersDialog.show(this, filter) { newFilter ->
            filter = newFilter
            render()
        }
    }

    private fun openPost(post: Post) {
        (activity as? MainActivity)?.openFragment(
            PostDetailFragment.newInstance(post.id),
            addToBackStack = true
        )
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
