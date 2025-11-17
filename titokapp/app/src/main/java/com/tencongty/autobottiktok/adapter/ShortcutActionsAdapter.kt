package com.tencongty.autobottiktok.adapter

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.tencongty.autobottiktok.R
import com.tencongty.autobottiktok.model.ShortcutAction

/**
 * Adapter cho RecyclerView hiển thị danh sách các hành động trong shortcut
 */
class ShortcutActionsAdapter(
    private val actions: List<ShortcutAction>,
    private val onActionStateChanged: (ShortcutAction, Boolean) -> Unit
) : RecyclerView.Adapter<ShortcutActionsAdapter.ActionViewHolder>() {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ActionViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.shortcut_action_item, parent, false)
        return ActionViewHolder(view)
    }

    override fun onBindViewHolder(holder: ActionViewHolder, position: Int) {
        val action = actions[position]
        holder.bind(action)
    }

    override fun getItemCount(): Int = actions.size

    inner class ActionViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val checkBox: CheckBox = itemView.findViewById(R.id.actionCheckBox)
        private val nameText: TextView = itemView.findViewById(R.id.actionNameText)
        private val descriptionText: TextView = itemView.findViewById(R.id.actionDescriptionText)
        private val iconView: ImageView = itemView.findViewById(R.id.actionIconView)

        fun bind(action: ShortcutAction) {
            nameText.setText(action.nameResId)
            descriptionText.setText(action.descriptionResId)
            iconView.setImageResource(action.iconResId)
            
            // Thiết lập trạng thái ban đầu cho checkbox
            checkBox.isChecked = action.isEnabled
            
            // Thiết lập sự kiện khi checkbox thay đổi
            checkBox.setOnCheckedChangeListener { _, isChecked ->
                action.isEnabled = isChecked
                onActionStateChanged(action, isChecked)
            }
            
            // Thêm sự kiện click vào item để toggle checkbox
            itemView.setOnClickListener {
                checkBox.isChecked = !checkBox.isChecked
            }
        }
    }
} 