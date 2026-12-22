package com.lorenzomarci.sosring

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.lorenzomarci.sosring.databinding.ItemVipNumberBinding

class VipNumbersAdapter(
    private val onOpen: (VipContact) -> Unit,
    private val onPosition: (VipContact) -> Unit
) : ListAdapter<VipContact, VipNumbersAdapter.ViewHolder>(DiffCallback) {

    object DiffCallback : DiffUtil.ItemCallback<VipContact>() {
        override fun areItemsTheSame(old: VipContact, new: VipContact) = old.number == new.number
        override fun areContentsTheSame(old: VipContact, new: VipContact) = old == new
    }

    inner class ViewHolder(private val binding: ItemVipNumberBinding) : RecyclerView.ViewHolder(binding.root) {

        fun bind(contact: VipContact, position: Int) {
            val context = binding.root.context
            val summary = ContactViews.summaryOf(context, contact)
            val silent = summary.kind == SummaryKind.SILENT
            val following = summary.kind == SummaryKind.FOLLOWING

            binding.tvAvatar.text = ContactViews.initials(contact.name)
            binding.tvAvatar.setBackgroundResource(
                when {
                    silent -> R.drawable.bg_avatar_circle_off
                    position % 2 == 1 -> R.drawable.bg_avatar_circle_alt
                    else -> R.drawable.bg_avatar_circle
                }
            )
            binding.tvName.text = contact.name
            binding.tvSummary.text = ContactViews.shortText(context, contact, summary, System.currentTimeMillis())
            binding.tvSummary.setTextColor(context.getColor(if (silent) R.color.danger else R.color.ink_secondary))
            ContactViews.showBattery(binding.tvBattery, summary.battery, summary.charging)

            binding.btnPosition.visibility =
                if (Push.canRequestLocation(context, contact.number)) View.VISIBLE else View.GONE
            binding.btnPosition.setBackgroundResource(
                if (following) R.drawable.bg_circle_action else R.drawable.bg_circle_soft
            )
            binding.btnPosition.setColorFilter(
                ThemeManager.color(context, if (following) R.attr.tokenOnAction else R.attr.tokenOnSoft)
            )
            binding.btnPosition.contentDescription = context.getString(R.string.contact_position_of, contact.name)
            binding.btnPosition.setOnClickListener { onPosition(contact) }
            binding.root.setOnClickListener { onOpen(contact) }
            binding.btnMore.setOnClickListener { onOpen(contact) }
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder =
        ViewHolder(ItemVipNumberBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: ViewHolder, position: Int) = holder.bind(getItem(position), position)
}
