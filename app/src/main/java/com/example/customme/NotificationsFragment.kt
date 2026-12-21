package com.example.customme

import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.Toast
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.customme.databinding.FragmentNotificationsBinding
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Экран «Уведомления»: чужие комментарии к моим публикациям —
 * кто написал, когда, к какой публикации и сам текст (одна строка).
 *
 * Нажатие на уведомление открывает публикацию, прокручивая
 * к нужному комментарию (см. [PostDetailFragment]).
 *
 * Загрузка одноразовая — при открытии экрана и при возврате
 * с публикации (onResume), без опроса сервера по таймеру.
 */
class NotificationsFragment : Fragment(R.layout.fragment_notifications) {

    private var _binding: FragmentNotificationsBinding? = null
    private val binding get() = _binding!!

    private var adapter: NotificationsAdapter? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentNotificationsBinding.bind(view)

        setupHeader()
        setupList()
        setupMenu()

        // Повтор загрузки по нажатю на текст ошибки.
        binding.tvNotificationsError.setOnClickListener { loadNotifications() }
    }

    override fun onResume() {
        super.onResume()
        // Повторяем загрузку после возврата с публикации — там могли
        // появиться новые комментарии.
        if (_binding != null) {
            loadNotifications()
        }
    }

    override fun onDestroyView() {
        adapter = null
        _binding = null
        super.onDestroyView()
    }

    private fun setupHeader() {
        binding.btnBack.setOnClickListener {
            parentFragmentManager.popBackStack()
        }
    }

    private fun setupList() {
        val listAdapter = NotificationsAdapter { item -> openPost(item) }
        adapter = listAdapter

        binding.rvNotifications.layoutManager = LinearLayoutManager(requireContext())
        binding.rvNotifications.adapter = listAdapter
    }

    private fun loadNotifications() {
        if (_binding == null) return

        // Спиннер — только пока список пуст (не мигаем при обновлении).
        binding.tvNotificationsError.isVisible = false
        binding.tvNotificationsEmpty.isVisible = false
        binding.progressNotifications.isVisible = adapter?.itemCount == 0

        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val items = NotificationRepository.loadCommentNotifications()
                render(items)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.w(TAG, "не удалось загрузить уведомления", error)

                if (_binding != null) {
                    binding.progressNotifications.isVisible = false

                    if (adapter?.itemCount == 0) {
                        // Список пуст — показываем ошибку с возможностью повтора.
                        binding.tvNotificationsError.text =
                            "${FirebaseErrorMapper.message(error)}\n\nнажмите, чтобы повторить"
                        binding.tvNotificationsError.isVisible = true
                    } else {
                        // Уже что-то показано — просто оповещаем о сбое обновления.
                        Toast.makeText(
                            requireContext(),
                            "не удалось обновить уведомления",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
        }
    }

    private fun render(items: List<NotificationItem>) {
        val listAdapter = adapter ?: return
        if (_binding == null) return

        listAdapter.submitList(items)

        binding.progressNotifications.isVisible = false
        binding.tvNotificationsError.isVisible = false
        binding.tvNotificationsEmpty.isVisible = items.isEmpty()
        binding.rvNotifications.isVisible = items.isNotEmpty()
    }

    /** Открывает публикацию, на которую оставлен комментарий. */
    private fun openPost(item: NotificationItem) {
        (activity as? MainActivity)?.openFragment(
            PostDetailFragment.newInstance(item.postId, item.commentId),
            addToBackStack = true
        )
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
        // Уже на экране уведомлений — повторное нажатие ничего не делает.
        binding.btnNotifications.setOnClickListener { }
        binding.btnCart.setOnClickListener { showComingSoon("Корзина") }
        binding.btnSettings.setOnClickListener {
            (activity as? MainActivity)?.openFragment(
                SettingsFragment(),
                addToBackStack = true
            )
        }
    }

    private fun showComingSoon(section: String) {
        Toast.makeText(requireContext(), "$section — в разработке", Toast.LENGTH_SHORT).show()
    }

    companion object {
        private const val TAG = "NotificationsFragment"
    }
}
