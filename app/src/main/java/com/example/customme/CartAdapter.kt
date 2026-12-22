package com.example.customme

import android.annotation.SuppressLint
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.example.customme.databinding.ItemCartBinding

/**
 * Список объявлений в корзине: обложка, название, цена, доставка.
 *
 * Тап по карточке открывает объявление, «убрать» — убирает из корзины,
 * долгое нажатие — выбирает товар для оформления (подсветка карточки).
 * В режиме оформления ([showRemove] = false) кнопка «убрать» скрыта.
 */
class CartAdapter(
    private val onItemClick: (Post) -> Unit,
    private val onRemoveClick: (Post) -> Unit,
    private val onSelectionChanged: (Set<String>) -> Unit = {},
    private val showRemove: Boolean = true
) : RecyclerView.Adapter<CartAdapter.CartViewHolder>() {

    private var items: List<Post> = emptyList()

    /** id выбранных долгим нажатием товаров. */
    private val selectedIds = linkedSetOf<String>()

    fun submitList(newItems: List<Post>) {
        items = newItems

        // Выбравшиеся товары могли быть убраны из корзины — чистим выбор
        // и, если что-то отвалилось, сообщаем об этом наружу (кнопка оформления).
        val before = selectedIds.size
        selectedIds.retainAll(newItems.map { post -> post.id }.toSet())
        if (selectedIds.size != before) {
            onSelectionChanged(selectedIds.toSet())
        }

        notifyDataSetChanged()
    }

    /** Выбранные товары в порядке списка. */
    fun selectedPosts(): List<Post> = items.filter { post -> post.id in selectedIds }

    /** Снимает выделение — после оформления заказа. */
    fun clearSelection() {
        if (selectedIds.isEmpty()) return
        selectedIds.clear()
        notifyDataSetChanged()
        onSelectionChanged(emptySet())
    }

    /** Долгое нажатие переключает выбор товара. */
    private fun toggleSelection(post: Post) {
        if (!selectedIds.remove(post.id)) {
            selectedIds.add(post.id)
        }
        notifyDataSetChanged()
        onSelectionChanged(selectedIds.toSet())
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): CartViewHolder {
        val binding = ItemCartBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return CartViewHolder(binding)
    }

    @SuppressLint("NotifyDataSetChanged") // Выделение — не изменение данных списка.
    override fun onBindViewHolder(holder: CartViewHolder, position: Int) {
        val post = items[position]
        val selected = post.id in selectedIds

        with(holder.binding) {
            itemTitle.text = post.title
            itemPrice.text = post.priceLabel ?: ""

            val delivery = post.deliveryLabel
            itemDelivery.isVisible = delivery.isNotBlank()
            itemDelivery.text = delivery

            val cover = post.coverUrl
            if (cover.isNullOrBlank()) {
                itemImage.setImageResource(android.R.drawable.ic_menu_gallery)
            } else {
                itemImage.load(Cloudinary.optimized(cover, 400)) {
                    crossfade(true)
                    placeholder(android.R.drawable.ic_menu_gallery)
                    error(android.R.drawable.ic_menu_gallery)
                }
            }

            // Выбранный товар подсвечен — видно, что уйдёт в оформление.
            root.setCardBackgroundColor(
                ContextCompat.getColor(
                    root.context,
                    if (selected) R.color.selected_item else R.color.white
                )
            )

            btnRemove.isVisible = showRemove
            btnRemove.setOnClickListener { onRemoveClick(post) }

            root.setOnClickListener { onItemClick(post) }
            root.setOnLongClickListener {
                toggleSelection(post)
                true
            }
        }
    }

    override fun getItemCount(): Int = items.size

    class CartViewHolder(val binding: ItemCartBinding) :
        RecyclerView.ViewHolder(binding.root)
}
