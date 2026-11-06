package com.example.cardmanager.ui.view

import android.content.Context
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.example.cardmanager.R

/** 出库与库存复用：名称优先、数量辅助、保留选中下划线占位防止跳动。 */
class TypeTabView(context: Context) : LinearLayout(context) {
    private val density = resources.displayMetrics.density
    private val compact = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE ||
        (resources.configuration.screenHeightDp < 650 && resources.configuration.fontScale > 1.15f)
    private val title = TextView(context).apply {
        textSize = if (compact) 18f else 20f
        setTypeface(typeface, Typeface.BOLD)
        maxWidth = (220 * density).toInt()
        gravity = Gravity.CENTER
    }
    private val count = TextView(context).apply {
        textSize = 11f
        gravity = Gravity.CENTER
        setPadding(0, (4 * density).toInt(), 0, 0)
    }
    private val indicator = View(context).apply { setBackgroundResource(R.drawable.bg_tab_indicator) }

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER
        minimumHeight = ((if (compact) 56 else 72) * density).toInt()
        minimumWidth = (124 * density).toInt()
        setPadding((16 * density).toInt(), ((if (compact) 4 else 8) * density).toInt(), (16 * density).toInt(), 0)
        val value = android.util.TypedValue()
        context.theme.resolveAttribute(android.R.attr.selectableItemBackground, value, true)
        setBackgroundResource(value.resourceId)
        isClickable = true
        isFocusable = true
        addView(LinearLayout(context).apply {
            orientation = VERTICAL
            gravity = Gravity.CENTER
            addView(title)
            addView(count)
        })
        addView(indicator, LayoutParams(LayoutParams.MATCH_PARENT, (3 * density).toInt()).apply {
            topMargin = ((if (compact) 4 else 10) * density).toInt()
        })
    }

    fun bind(key: String, name: String, available: Int, selected: Boolean) {
        tag = key
        isSelected = selected
        title.text = name
        count.text = "$available 张可用"
        title.setTextColor(ContextCompat.getColor(context, if (selected) R.color.brand else R.color.text_primary))
        count.setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
        indicator.visibility = if (selected) View.VISIBLE else View.INVISIBLE
        contentDescription = "$name，$available 张可用${if (selected) "，已选中" else ""}"
    }
}
