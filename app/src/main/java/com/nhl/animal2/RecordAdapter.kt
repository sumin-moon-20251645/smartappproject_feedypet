package com.nhl.animal2

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.widget.ImageView
import android.widget.TextView
import androidx.cardview.widget.CardView
import androidx.recyclerview.widget.RecyclerView

class RecordAdapter(
    private val onRecordSelected: (Record) -> Unit
) : RecyclerView.Adapter<RecordAdapter.RecordViewHolder>() {

    private val recordList = mutableListOf<Record>()
    private var groupMembersByGroup = emptyMap<String, List<GroupMember>>()
    private var selectedRecordId: String? = null

    fun submitItems(items: List<Record>) {
        recordList.clear()
        recordList.addAll(items)
        if (recordList.none { it.selectionKey() == selectedRecordId }) selectedRecordId = null
        notifyDataSetChanged()
    }

    fun selectRecord(recordId: String?) {
        selectedRecordId = recordId
        notifyDataSetChanged()
    }

    fun setGroupMembersByGroup(members: Map<String, List<GroupMember>>) {
        groupMembersByGroup = members
        notifyDataSetChanged()
    }

    fun itemAt(position: Int): Record? = recordList.getOrNull(position)

    inner class RecordViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val card: CardView = itemView.findViewById(R.id.cardRecord)
        val ivIcon: ImageView = itemView.findViewById(R.id.ivIcon)
        val tvTitle: TextView = itemView.findViewById(R.id.tvTitle)
        val tvPetName: TextView = itemView.findViewById(R.id.tvPetName)
        val tvDate: TextView = itemView.findViewById(R.id.tvDate)
        val tvAssignee: TextView = itemView.findViewById(R.id.tvAssignee)
        val tvMemo: TextView = itemView.findViewById(R.id.tvMemo)
        val tvReactions: TextView = itemView.findViewById(R.id.tvReactions)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecordViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_record, parent, false)
        return RecordViewHolder(view)
    }

    override fun onBindViewHolder(holder: RecordViewHolder, position: Int) {
        val record = recordList[position]
        holder.ivIcon.setImageResource(
            when {
                record.type.contains("산책") -> R.drawable.ic_walk
                record.type.contains("병원") -> R.drawable.ic_hospital
                record.type.contains("약") -> R.drawable.ic_medicine
                else -> R.drawable.ic_heart
            }
        )
        holder.tvTitle.text = record.title
        holder.tvPetName.text = record.petName
        holder.tvDate.text = listOf(record.date.replace("-", "."), record.recordTime)
            .filter { it.isNotBlank() }
            .joinToString(" · ")
        holder.tvAssignee.text =
            record.completedByDisplayName(groupMembersByGroup[record.groupId].orEmpty())
        holder.tvMemo.visibility = if (record.memo.isBlank()) View.GONE else View.VISIBLE
        holder.tvMemo.text = record.memo
        val reactionSummary = RecordReactions.summarize(record.reactions)
        holder.tvReactions.visibility = if (reactionSummary.isBlank()) View.GONE else View.VISIBLE
        holder.tvReactions.text = reactionSummary
        val selected = record.selectionKey() == selectedRecordId
        holder.card.foreground = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = holder.card.radius
            setColor(Color.TRANSPARENT)
            setStroke(
                (2 * holder.itemView.resources.displayMetrics.density).toInt().coerceAtLeast(1),
                if (selected) Color.rgb(74, 107, 93) else Color.TRANSPARENT
            )
        }
        holder.itemView.scaleX = if (selected) 0.97f else 1f
        holder.itemView.scaleY = if (selected) 0.97f else 1f
        holder.itemView.setOnClickListener {
            onRecordSelected(record)
        }
    }

    override fun getItemCount(): Int {
        return recordList.size
    }
}