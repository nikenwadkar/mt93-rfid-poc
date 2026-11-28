package com.example.mt93rfidpoc.ui

import android.graphics.Color
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.mt93rfidpoc.data.ScanEntity
import com.example.mt93rfidpoc.databinding.ItemScanBinding

class ScanAdapter : ListAdapter<ScanEntity, ScanAdapter.ScanViewHolder>(DiffCallback) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ScanViewHolder {
        val binding = ItemScanBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return ScanViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ScanViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    class ScanViewHolder(
        private val binding: ItemScanBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(scan: ScanEntity) {
            binding.tvEpc.text = scan.epc
            binding.tvTimestamp.text = "${scan.timestamp}  •  ${scan.type} (${scan.deviceId})"

            if (scan.synced) {
                binding.tvStatus.text = "SYNCED"
                binding.tvStatus.setTextColor(Color.parseColor("#1B5E20"))
                binding.tvStatus.setBackgroundColor(Color.parseColor("#E8F5E9"))
            } else {
                binding.tvStatus.text = "PENDING"
                binding.tvStatus.setTextColor(Color.parseColor("#E65100"))
                binding.tvStatus.setBackgroundColor(Color.parseColor("#FFF3E0"))
            }
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<ScanEntity>() {
        override fun areItemsTheSame(oldItem: ScanEntity, newItem: ScanEntity): Boolean {
            return oldItem.id == newItem.id
        }

        override fun areContentsTheSame(oldItem: ScanEntity, newItem: ScanEntity): Boolean {
            return oldItem == newItem
        }
    }
}
