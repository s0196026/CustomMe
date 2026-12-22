package com.example.customme

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.example.customme.databinding.ItemCartBinding

/**
 * Список объявлений в корзине: обложка, название, цена, доставка.
 * Тап по карточке открывает объявление, «убрать» — убирает из корзины.
 */
class CartAdapter(
    private val onItemClick: (Post) -> Unit,
    private val onRemoveClick: (Post) -> Unit
) : RecyclerView.Adapter<CartAdapter.CartViewHolder>() {

    private var items: List<Post> = emptyList()

    fun submitList(newItems: List<Post>) {
        items = newItems
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): CartViewHolder {
        val binding = ItemCartBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return CartViewHolder(binding)
    }

    override fun onBindViewHolder(holder: CartViewHolder, position: Int) {
        val post = items[position]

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

            root.setOnClickListener { onItemClick(post) }
            btnRemove.setOnClickListener { onRemoveClick(post) }
        }
    }

    override fun getItemCount(): Int = items.size

    class CartViewHolder(val binding: ItemCartBinding) :
        RecyclerView.ViewHolder(binding.root)
}
