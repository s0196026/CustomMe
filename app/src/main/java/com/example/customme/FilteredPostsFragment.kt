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
import com.example.customme.databinding.FragmentFilteredPostsBinding
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Список публикаций, отфильтрованных по ярлыку или по сложности —
 * открывается нажатием на ярлык или сложность на экране публикации.
 *
 * Фильтр задаётся в [newInstance]: ровно одно из значений tag / complexity.
 * Фильтрация — в памяти поверх ленты: так старые публикации со сложностью
 * словами («средний» и т.п.) находятся через [PostComplexity.normalize],
 * а запрос к Firestore не требует составного индекса.
 */
class FilteredPostsFragment : Fragment(R.layout.fragment_filtered_posts) {

    private var _binding: FragmentFilteredPostsBinding? = null
    private val binding get() = _binding!!

    private lateinit var adapter: PostAdapter

    /** id избранных — для заливки сердечек и переключения по тапу. */
    private var favoriteIds: Set<String> = emptySet()

    /** id объявлений в корзине — для состояния иконки корзины. */
    private var cartIds: Set<String> = emptySet()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentFilteredPostsBinding.bind(view)

        binding.btnBack.setOnClickListener {
            parentFragmentManager.popBackStack()
        }

        binding.tvFilterTitle.text = filterTitle()

        setupPosts()
        loadPosts()
    }

    /** «#винтаж» для ярлыка, «сложность: ★★» — для сложности. */
    private fun filterTitle(): String {
        val tag = arguments?.getString(ARG_TAG)
        val complexity = arguments?.getString(ARG_COMPLEXITY)

        return when {
            !tag.isNullOrBlank() -> "#$tag"
            !complexity.isNullOrBlank() -> "сложность: $complexity"
            else -> "публикации"
        }
    }

    private fun setupPosts() {
        adapter = PostAdapter(
            showFilters = false,
            onPostClick = { post -> openPost(post) },
            onMenuClick = { post -> openPost(post) },
            onFavoriteClick = { post -> toggleFavorite(post) },
            onCartClick = { post -> toggleCart(post) }
        )

        binding.rvPosts.layoutManager = GridLayoutManager(requireContext(), 2)
        binding.rvPosts.adapter = adapter
    }

    private fun loadPosts() {
        // Локальные val: значения фильтра не меняются на время жизни экрана.
        val tag = arguments?.getString(ARG_TAG)
        val complexity = arguments?.getString(ARG_COMPLEXITY)

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                try {
                    combine(
                        PostRepository.observeFeed(),
                        FavoritesRepository.observeFavoriteIds(),
                        CartRepository.observeCartIds()
                    ) { posts, ids, cart -> Triple(posts, ids, cart) }
                        .collect { (posts, ids, cart) ->
                            if (_binding == null) return@collect

                            favoriteIds = ids
                            cartIds = cart
                            adapter.setFavoriteIds(ids)
                            adapter.setCartIds(cart)

                            val filtered = posts.filter { post ->
                                if (tag != null) {
                                    tag in post.tags
                                } else {
                                    PostComplexity.normalize(post.complexity) == complexity
                                }
                            }

                            adapter.submitList(filtered)
                            binding.tvEmpty.isVisible = filtered.isEmpty()
                        }
                } catch (error: CancellationException) {
                    throw error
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

    /** Сердечко: добавляет публикацию в избранное или убирает оттуда. */
    private fun toggleFavorite(post: Post) {
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                FavoritesRepository.setFavorite(post.id, favorite = post.id !in favoriteIds)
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

    /** Корзина: кладёт или убирает объявление. */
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

    private fun openPost(post: Post) {
        (activity as? MainActivity)?.openFragment(
            PostDetailFragment.newInstance(post.id),
            addToBackStack = true
        )
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val ARG_TAG = "tag"
        private const val ARG_COMPLEXITY = "complexity"

        /**
         * @param tag показать все публикации с этим ярлыком
         * @param complexity показать все публикации с этой сложностью (звёздами)
         */
        fun newInstance(tag: String? = null, complexity: String? = null): FilteredPostsFragment {
            return FilteredPostsFragment().apply {
                arguments = Bundle().apply {
                    if (tag != null) putString(ARG_TAG, tag)
                    if (complexity != null) putString(ARG_COMPLEXITY, complexity)
                }
            }
        }
    }
}
