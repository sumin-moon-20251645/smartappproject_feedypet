package com.nhl.animal2

import android.view.View
import android.widget.TextView

object BottomNav {
    fun setActive(root: View, activeId: Int) {
        val tabs = listOf(
            R.id.btnNavCare,
            R.id.btnNavRecord,
            R.id.btnNavCalendar,
            R.id.btnNavGroup
        )
        tabs.forEach { tabId ->
            val tab = root.findViewById<View>(tabId) ?: return@forEach
            val selected = tabId == activeId
            tab.background = if (selected) {
                root.context.getDrawable(R.drawable.bg_tag_rounded)
            } else {
                null
            }
            tab.scaleX = if (selected) 0.94f else 1f
            tab.scaleY = if (selected) 0.94f else 1f

            val labelId = when (tabId) {
                R.id.btnNavCare -> R.id.tvNavCare
                R.id.btnNavRecord -> R.id.tvNavRecord
                R.id.btnNavCalendar -> R.id.tvNavCalendar
                R.id.btnNavGroup -> R.id.tvNavGroup
                else -> 0
            }
            if (labelId != 0) {
                root.findViewById<TextView>(labelId)?.setTextColor(
                    root.context.getColor(if (selected) R.color.cocoa else R.color.text_secondary)
                )
            }
        }
    }
}

