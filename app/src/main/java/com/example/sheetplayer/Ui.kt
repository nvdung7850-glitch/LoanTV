package com.example.sheetplayer

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.widget.Button

object Ui {
    val BG = Color.parseColor("#0F1419")
    val CARD = Color.parseColor("#18202A")
    val CARD_FOCUS = Color.parseColor("#22303D")
    val TEAL = Color.parseColor("#2DD4BF")
    val TEXT = Color.parseColor("#E8EDF2")
    val MUTED = Color.parseColor("#9AA7B4")

    fun dp(c: Context, v: Int) = (v * c.resources.displayMetrics.density).toInt()

    fun shape(color: Int, radius: Float, stroke: Int = 0, strokeColor: Int = 0) =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = radius
            if (stroke > 0) setStroke(stroke, strokeColor)
        }

    /** Nền đổi khi được chọn bằng remote (focus) hoặc nhấn. */
    fun states(normal: Drawable, focused: Drawable) = StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_focused), focused)
        addState(intArrayOf(android.R.attr.state_pressed), focused)
        addState(intArrayOf(android.R.attr.state_selected), focused)
        addState(intArrayOf(), normal)
    }

    fun button(c: Context, label: String, filled: Boolean, size: Float = 14f): Button = Button(c).apply {
        text = label
        setAllCaps(false)
        textSize = size
        typeface = Typeface.DEFAULT_BOLD
        minHeight = 0; minimumHeight = 0; minWidth = 0; minimumWidth = 0
        stateListAnimator = null
        val r = dp(c, 12).toFloat()
        val fill = if (filled) TEAL else Color.TRANSPARENT
        val edge = if (filled) Color.TRANSPARENT else Color.parseColor("#3A4756")
        background = states(
            shape(fill, r, if (filled) 0 else dp(c, 1), edge),
            shape(fill, r, dp(c, 3), Color.WHITE)
        )
        setTextColor(if (filled) BG else TEXT)
        setPadding(dp(c, 16), 0, dp(c, 16), 0)
    }
}
