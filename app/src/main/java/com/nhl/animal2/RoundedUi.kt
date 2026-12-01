package com.nhl.animal2

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.ViewGroup
import android.widget.TextView

object RoundedUi {
    fun chip(
        context: Context,
        text: String,
        backgroundColor: Int = Color.rgb(238, 244, 236),
        textColor: Int = Color.rgb(58, 91, 67)
    ): TextView = TextView(context).apply {
        this.text = text
        textSize = 14f
        setTextColor(textColor)
        setPadding(dp(context, 12), dp(context, 7), dp(context, 12), dp(context, 7))
        background = GradientDrawable().apply {
            cornerRadius = dp(context, 18).toFloat()
            setColor(backgroundColor)
        }
        layoutParams = ViewGroup.MarginLayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            marginEnd = dp(context, 6)
            bottomMargin = dp(context, 4)
        }
    }

    fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()
}
