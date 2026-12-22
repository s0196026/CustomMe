package com.example.customme

import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.customme.databinding.FragmentCheckoutBinding
import kotlinx.coroutines.launch

/**
 * Оформление заказа: выбранные в корзине товары, сумма и адрес пункта выдачи.
 *
 * Успешное оформление создаёт заказы ([OrderRepository.createOrders] —
 * по документу на продавца), убирает купленное из корзины и возвращает
 * назад в корзину.
 */
class CheckoutFragment : Fragment(R.layout.fragment_checkout) {

    private var _binding: FragmentCheckoutBinding? = null
    private val binding get() = _binding!!

    private lateinit var adapter: CartAdapter

    /** Товары заказа — загружаются по id из аргументов. */
    private var checkoutPosts: List<Post> = emptyList()

    /** Оформление уже отправлено — не даём создать заказ дважды. */
    private var submitting = false

    private val postIds: List<String>
        get() = arguments?.getStringArrayList(ARG_POST_IDS).orEmpty()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentCheckoutBinding.bind(view)

        binding.btnBack.setOnClickListener {
            parentFragmentManager.popBackStack()
        }

        binding.btnCreateOrder.setOnClickListener { createOrder() }

        // Ошибка обязательного поля гаснет, как только пользователь начал вводить.
        binding.etPickupPoint.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: android.text.Editable?) {
                if (_binding != null && !s.isNullOrBlank()) {
                    binding.tilPickupPoint.error = null
                }
            }
        })

        setupList()
        loadPosts()
    }

    private fun setupList() {
        // Тот же адаптер корзины: в оформлении кнопка «убрать» не нужна.
        adapter = CartAdapter(
            onItemClick = { },
            onRemoveClick = { },
            showRemove = false
        )

        binding.rvCheckout.layoutManager = LinearLayoutManager(requireContext())
        binding.rvCheckout.adapter = adapter
    }

    private fun loadPosts() {
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                checkoutPosts = PostRepository.getPostsByIds(postIds)
                    .filter { post -> post.isListing }

                if (_binding == null) return@launch

                adapter.submitList(checkoutPosts)
                renderTotal()
                binding.btnCreateOrder.isEnabled = checkoutPosts.isNotEmpty()

                if (checkoutPosts.isEmpty()) {
                    Toast.makeText(
                        requireContext(),
                        "товары не найдены",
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

    /** Сумма заказа внизу списка товаров. */
    private fun renderTotal() {
        val total = checkoutPosts.sumOf { post -> post.price ?: 0.0 }
        binding.tvCheckoutTotal.text = "итого: ${Post.formatPrice(total)}"
    }

    private fun createOrder() {
        if (submitting || checkoutPosts.isEmpty()) return

        val pickupPoint = binding.etPickupPoint.text?.toString()?.trim().orEmpty()
        if (pickupPoint.isEmpty()) {
            binding.tilPickupPoint.error = "укажите адрес пункта выдачи"
            return
        }
        binding.tilPickupPoint.error = null

        submitting = true
        setLoading(true)

        viewLifecycleOwner.lifecycleScope.launch {
            try {
                OrderRepository.createOrders(checkoutPosts, pickupPoint)

                // Купленное убираем из корзины — списки обновятся живьём.
                checkoutPosts.forEach { post ->
                    CartRepository.setInCart(post.id, inCart = false)
                }

                if (_binding != null) {
                    Toast.makeText(
                        requireContext(),
                        "заказ оформлен",
                        Toast.LENGTH_SHORT
                    ).show()
                    parentFragmentManager.popBackStack()
                }
            } catch (error: Exception) {
                submitting = false
                if (_binding != null) {
                    setLoading(false)
                    Toast.makeText(
                        requireContext(),
                        FirebaseErrorMapper.message(error),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    private fun setLoading(loading: Boolean) {
        binding.btnCreateOrder.isEnabled = !loading
        binding.tilPickupPoint.isEnabled = !loading
        binding.etPickupPoint.isEnabled = !loading
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val ARG_POST_IDS = "post_ids"

        fun newInstance(postIds: List<String>): CheckoutFragment {
            return CheckoutFragment().apply {
                arguments = Bundle().apply {
                    putStringArrayList(ARG_POST_IDS, ArrayList(postIds))
                }
            }
        }
    }
}
