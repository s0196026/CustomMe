package com.example.customme

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.example.customme.databinding.ItemBlockedUserBinding

/** Список заблокированных пользователей: имя и кнопка «разблокировать». */
class BlockedUsersAdapter(
    private val onUnblock: (BlockedUser) -> Unit
) : RecyclerView.Adapter<BlockedUsersAdapter.BlockedViewHolder>() {

    private var users: List<BlockedUser> = emptyList()

    fun submitList(newUsers: List<BlockedUser>) {
        users = newUsers
        notifyDataSetChanged()
    }

    inner class BlockedViewHolder(val binding: ItemBlockedUserBinding) :
        RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): BlockedViewHolder {
        val binding = ItemBlockedUserBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return BlockedViewHolder(binding)
    }

    override fun getItemCount(): Int = users.size

    override fun onBindViewHolder(holder: BlockedViewHolder, position: Int) {
        val user = users[position]

        with(holder.binding) {
            tvBlockedName.text = user.name
            btnUnblock.setOnClickListener { onUnblock(user) }
        }
    }
}
