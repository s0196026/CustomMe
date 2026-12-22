package com.example.customme

import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.customme.databinding.FragmentCartBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Экран корзины (иконка корзины в панели меню профиля).
 *
 * Список объявлений, отмеченных иконкой корзины в ленте; тап по карточке
 * открывает объявление, «убрать» убирает его из корзины, «очистить» —
 * очищает корзину целиком. Обновление живое (слушатель документа пользователя).
 *
 * Долгое нажатие по товару выбирает его для оформления: карточка подсвечивается,
 * внизу появляется кнопка «перейти к оформлению» → [CheckoutFragment].
 */
class CartFragment : Fragment(R.layout.fragment_cart) {

    private var _binding: FragmentCartBinding? = null
    private val binding get() = _binding!!

    private lateinit var adapter: CartAdapter

    /** id в корзине — для быстрого переключения без ожидания слушателя. */
    private var cartIds: Set<String> = emptySet()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentCartBinding.bind(view)

        binding.btnBack.setOnClickListener {
            parentFragmentManager.popBackStack()
        }

        binding.btnClear.setOnClickListener { confirmClear() }

        binding.btnCheckout.setOnClickListener { openCheckout() }

        setupMenu()
        setupList()
        loadCart()
    }

    private fun setupMenu() {
        binding.btnMessages.setOnClickListener {
            (activity as? MainActivity)?.openFragment(
                ChatsFragment(),
                addToBackStack = true
            )
        }
        binding.btnFavorites.setOnClickListener {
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
        // Уже в корзине — повторное нажатие ничего не делает.
        binding.btnCart.setOnClickListener { }
        binding.btnSettings.setOnClickListener {
            (activity as? MainActivity)?.openFragment(
                SettingsFragment(),
                addToBackStack = true
            )
        }
    }

    private fun setupList() {
        adapter = CartAdapter(
            onItemClick = { post -> openPost(post) },
            onRemoveClick = { post -> removeFromCart(post) },
            onSelectionChanged = { selected -> renderCheckoutButton(selected.size) }
        )

        binding.rvCart.layoutManager = LinearLayoutManager(requireContext())
        binding.rvCart.adapter = adapter
    }

    /** Кнопка оформления видна только при выбранном товаре. */
    private fun renderCheckoutButton(selectedCount: Int) {
        if (_binding == null) return
        binding.btnCheckout.isVisible = selectedCount > 0
        binding.btnCheckout.text =
            if (selectedCount > 0) "перейти к оформлению ($selectedCount)"
            else "перейти к оформлению"
    }

    /** Переход к оформлению выбранных товаров. */
    private fun openCheckout() {
        val selected = adapter.selectedPosts()
        if (selected.isEmpty()) return

        (activity as? MainActivity)?.openFragment(
            CheckoutFragment.newInstance(selected.map { post -> post.id }),
            addToBackStack = true
        )
    }

    private fun loadCart() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                try {
                    CartRepository.observeCartIds().collect { ids ->
                        if (_binding == null) return@collect

                        cartIds = ids
                        binding.btnClear.isVisible = ids.isNotEmpty()

                        if (ids.isEmpty()) {
                            adapter.submitList(emptyList())
                            binding.tvEmpty.isVisible = true
                            return@collect
                        }

                        val myUid = FirebaseAuth.getInstance().currentUser?.uid
                        val posts = PostRepository.getPostsByIds(ids)
                            // Свои товары в корзине не показываем — их нельзя
                            // заказать у самого себя (Д-4).
                            .filter { post ->
                                post.isListing && post.authorId != myUid
                            }
                        if (_binding == null) return@collect

                        adapter.submitList(posts)
                        binding.tvEmpty.isVisible = posts.isEmpty()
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

    private fun openPost(post: Post) {
        (activity as? MainActivity)?.openFragment(
            PostDetailFragment.newInstance(post.id),
            addToBackStack = true
        )
    }

    /** Убирает объявление из корзины — список обновится живьём. */
    private fun removeFromCart(post: Post) {
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                CartRepository.setInCart(post.id, inCart = false)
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

    private fun confirmClear() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Очистить корзину?")
            .setMessage("Все объявления будут убраны из корзины.")
            .setNegativeButton("Отмена", null)
            .setPositiveButton("Очистить") { _, _ -> clearCart() }
            .show()
    }

    private fun clearCart() {
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                CartRepository.clear()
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

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
