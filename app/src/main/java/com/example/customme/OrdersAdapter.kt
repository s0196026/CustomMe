package com.example.customme

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import com.example.customme.databinding.ItemOrderBinding
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Список заказов в настройках: дата, сумма, контрагент, товары, пункт выдачи.
 *
 * [personLabel] — как называть вторую сторону: в «покупках» это продавец,
 * в «заказах» — покупатель.
 */
class OrdersAdapter(
    private val personLabel: (Order) -> String
) : RecyclerView.Adapter<OrdersAdapter.OrderViewHolder>() {

    private var items: List<Order> = emptyList()

    fun submitList(newItems: List<Order>) {
        items = newItems
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): OrderViewHolder {
        val binding = ItemOrderBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return OrderViewHolder(binding)
    }

    override fun onBindViewHolder(holder: OrderViewHolder, position: Int) {
        val order = items[position]

        with(holder.binding) {
            itemDate.text = DATE_FORMAT.format(Date(order.createdAt))
            itemTotal.text = order.totalPriceLabel

            itemPerson.text = personLabel(order)
            itemTitles.text = order.itemsLabel

            itemPickupPoint.text = "пункт выдачи: ${order.pickupPoint}"
            itemPickupPoint.isVisible = order.pickupPoint.isNotBlank()
        }
    }

    override fun getItemCount(): Int = items.size

    class OrderViewHolder(val binding: ItemOrderBinding) :
        RecyclerView.ViewHolder(binding.root)

    private companion object {
        val DATE_FORMAT = SimpleDateFormat("dd.MM.yyyy", Locale.getDefault())
    }
}
