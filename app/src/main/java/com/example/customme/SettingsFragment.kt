package com.example.customme

import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.Toast
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.customme.databinding.FragmentSettingsBinding
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Экран настроек: сворачивающийся список заблокированных пользователей
 * и выход из аккаунта. Панель меню профиля остаётся внизу — с тем же
 * положением и дизайном, что на экране профиля; активный раздел — «настройки».
 */
class SettingsFragment : Fragment(R.layout.fragment_settings) {

    private var _binding: FragmentSettingsBinding? = null
    private val binding get() = _binding!!

    private var blockedAdapter: BlockedUsersAdapter? = null

    /** Разделы заказов: покупки (я купил) и заказы (купили у меня). */
    private var purchasesAdapter: OrdersAdapter? = null
    private var salesAdapter: OrdersAdapter? = null

    /** Список развёрнут по умолчанию — как на открытии экрана. */
    private var blockedExpanded = true
    private var purchasesExpanded = true
    private var ordersExpanded = true

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentSettingsBinding.bind(view)

        setupHeader()
        setupBlockedList()
        setupOrders()
        setupLogout()
        setupMenu()

        loadBlocked()
        loadOrders()
    }

    override fun onDestroyView() {
        blockedAdapter = null
        purchasesAdapter = null
        salesAdapter = null
        _binding = null
        super.onDestroyView()
    }

    private fun setupHeader() {
        binding.btnBack.setOnClickListener {
            parentFragmentManager.popBackStack()
        }
    }

    // --- Заблокированные пользователи ---

    private fun setupBlockedList() {
        val adapter = BlockedUsersAdapter { blocked -> unblock(blocked) }
        blockedAdapter = adapter

        binding.rvBlocked.layoutManager = LinearLayoutManager(requireContext())
        binding.rvBlocked.adapter = adapter

        // Сворачивание/разворачивание списка: стрелка разворачивается на 180°.
        binding.btnBlockedToggle.setOnClickListener {
            blockedExpanded = !blockedExpanded

            binding.blockedContainer.isVisible = blockedExpanded
            binding.icBlockedArrow.rotation = if (blockedExpanded) 0f else 180f
        }
    }

    private fun loadBlocked() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                // Переподключение слушателя при обрыве — список обновляется вживую.
                while (true) {
                    try {
                        UserRepository.observeBlocked().collect { users ->
                            renderBlocked(users)
                        }
                        delay(RETRY_DELAY_MS)
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        Log.w(TAG, "Слушатель заблокированных оборвался", error)

                        if (_binding != null && blockedAdapter?.itemCount == 0) {
                            binding.tvBlockedError.isVisible = true
                            binding.tvBlockedError.text =
                                FirebaseErrorMapper.message(error)
                        }

                        delay(RETRY_DELAY_MS)
                    }
                }
            }
        }
    }

    private fun renderBlocked(users: List<BlockedUser>) {
        val adapter = blockedAdapter ?: return
        if (_binding == null) return

        adapter.submitList(users)

        binding.tvBlockedTitle.text = if (users.isEmpty()) {
            "заблокированные пользователи"
        } else {
            "заблокированные пользователи (${users.size})"
        }

        binding.tvBlockedEmpty.isVisible = users.isEmpty()
        binding.rvBlocked.isVisible = users.isNotEmpty()
        binding.tvBlockedError.isVisible = false
    }

    private fun unblock(user: BlockedUser) {
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                UserRepository.unblock(user.uid)
                Toast.makeText(
                    requireContext(),
                    "пользователь «${user.name}» разблокирован",
                    Toast.LENGTH_SHORT
                ).show()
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

    // --- Заказы: покупки и заказы ---

    private fun setupOrders() {
        purchasesAdapter = OrdersAdapter { order ->
            "продавец: ${order.sellerName.ifBlank { "пользователь" }}"
        }
        binding.rvPurchases.layoutManager = LinearLayoutManager(requireContext())
        binding.rvPurchases.adapter = purchasesAdapter

        salesAdapter = OrdersAdapter { order ->
            "покупатель: ${order.buyerName.ifBlank { "пользователь" }}"
        }
        binding.rvOrders.layoutManager = LinearLayoutManager(requireContext())
        binding.rvOrders.adapter = salesAdapter

        // Сворачивание разделов — как у заблокированных пользователей.
        binding.btnPurchasesToggle.setOnClickListener {
            purchasesExpanded = !purchasesExpanded
            binding.purchasesContainer.isVisible = purchasesExpanded
            binding.icPurchasesArrow.rotation = if (purchasesExpanded) 0f else 180f
        }
        binding.btnOrdersToggle.setOnClickListener {
            ordersExpanded = !ordersExpanded
            binding.ordersContainer.isVisible = ordersExpanded
            binding.icOrdersArrow.rotation = if (ordersExpanded) 0f else 180f
        }
    }

    /** Два живых списка заказов: мои покупки и заказы сделанные у меня. */
    private fun loadOrders() {
        observeOrders(OrderRepository.observePurchases()) { orders ->
            renderPurchases(orders)
        }
        observeOrders(OrderRepository.observeSales()) { orders ->
            renderSales(orders)
        }
    }

    /**
     * Подписка на один список заказов с повтором при обрыве —
     * тот же приём, что у заблокированных пользователей.
     */
    private fun observeOrders(
        flow: kotlinx.coroutines.flow.Flow<List<Order>>,
        render: (List<Order>) -> Unit
    ) {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    try {
                        flow.collect { orders ->
                            if (_binding != null) render(orders)
                        }
                        delay(RETRY_DELAY_MS)
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        Log.w(TAG, "Слушатель заказов оборвался", error)
                        delay(RETRY_DELAY_MS)
                    }
                }
            }
        }
    }

    private fun renderPurchases(orders: List<Order>) {
        if (_binding == null) return

        purchasesAdapter?.submitList(orders)
        binding.tvPurchasesTitle.text =
            if (orders.isEmpty()) "покупки" else "покупки (${orders.size})"
        binding.tvPurchasesEmpty.isVisible = orders.isEmpty()
        binding.rvPurchases.isVisible = orders.isNotEmpty()
    }

    private fun renderSales(orders: List<Order>) {
        if (_binding == null) return

        salesAdapter?.submitList(orders)
        binding.tvOrdersTitle.text =
            if (orders.isEmpty()) "заказы" else "заказы (${orders.size})"
        binding.tvOrdersEmpty.isVisible = orders.isEmpty()
        binding.rvOrders.isVisible = orders.isNotEmpty()
    }

    // --- Выход из аккаунта ---

    private fun setupLogout() {
        binding.btnLogout.setOnClickListener {
            ProfileSettings.showLogoutDialog(this)
        }
    }

    // --- Меню профиля ---

    private fun setupMenu() {
        binding.btnMessages.setOnClickListener {
            (activity as? MainActivity)?.openFragment(
                ChatsFragment(),
                addToBackStack = true
            )
        }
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
        // «Настройки» — текущий экран, повторное нажатие ничего не делает.
        binding.btnSettings.setOnClickListener { }
    }

    companion object {
        private const val TAG = "SettingsFragment"
        private const val RETRY_DELAY_MS = 3_000L
    }
}
