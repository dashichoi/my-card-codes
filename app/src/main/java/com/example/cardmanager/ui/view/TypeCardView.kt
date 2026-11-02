package com.example.cardmanager.ui.view

import android.content.Context
import android.util.AttributeSet
import android.util.TypedValue
import android.view.LayoutInflater
import androidx.core.content.ContextCompat
import com.example.cardmanager.R
import com.example.cardmanager.data.CardType
import com.example.cardmanager.databinding.ViewTypecardBinding
import com.google.android.material.card.MaterialCardView

/**
 * 发货页的类型卡：A 墨绿 / B 靛蓝，选中时换底色并高亮描边。
 */
class TypeCardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : MaterialCardView(context, attrs) {

    private val binding = ViewTypecardBinding.inflate(LayoutInflater.from(context), this, true)
    private val density = resources.displayMetrics.density

    private val brand = ContextCompat.getColor(context, R.color.brand)
    private val brandContainer = ContextCompat.getColor(context, R.color.brand_container)
    private val brandTextMuted = ContextCompat.getColor(context, R.color.brand_text_muted)
    private val onBrandContainer = ContextCompat.getColor(context, R.color.on_brand_container)
    private val indigo = ContextCompat.getColor(context, R.color.indigo)
    private val indigoContainer = ContextCompat.getColor(context, R.color.indigo_container)
    private val indigoText = ContextCompat.getColor(context, R.color.indigo_text)
    private val cardSurface = ContextCompat.getColor(context, R.color.surface_card)
    private val outline = ContextCompat.getColor(context, R.color.outline)
    private val textPrimary = ContextCompat.getColor(context, R.color.text_primary)
    private val textSecondary = ContextCompat.getColor(context, R.color.text_secondary)
    private val surfaceContainer = ContextCompat.getColor(context, R.color.surface_container)

    init {
        radius = 20f * density
        cardElevation = 0f
        isClickable = true
        isFocusable = true
        val tv = TypedValue()
        if (context.theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true)) {
            foreground = ContextCompat.getDrawable(context, tv.resourceId)
        }
    }

    fun bind(
        type: String,
        displayName: String,
        unused: Int,
        generated: Int,
        shipped: Int,
        selected: Boolean
    ) {
        // 颜色按 key 轮换，支持任意多个类型
        val paletteIndex = Math.abs(type.hashCode()) % 2
        val isFirst = paletteIndex == 0
        binding.badge.text = type
        binding.typeName.text = displayName
        binding.count.text = unused.toString()
        binding.sub.text = context.getString(R.string.deliver_type_counts, generated, shipped)
        binding.tick.visibility = if (selected) VISIBLE else GONE

        val accent = if (isFirst) brand else indigo
        val accentContainer = if (isFirst) brandContainer else indigoContainer
        val accentText = if (isFirst) brandTextMuted else indigoText

        if (selected) {
            setCardBackgroundColor(accentContainer)
            strokeColor = accent
            strokeWidth = (1.5f * density).toInt()
            binding.tick.imageTintList = android.content.res.ColorStateList.valueOf(accent)
            binding.typeName.setTextColor(accentText)
            binding.countUnit.setTextColor(accentText)
            binding.sub.setTextColor(accentText)
            binding.badge.backgroundTintList = android.content.res.ColorStateList.valueOf(accent)
            binding.badge.setTextColor(
                ContextCompat.getColor(context, if (isFirst) R.color.on_primary else R.color.white)
            )
        } else {
            setCardBackgroundColor(cardSurface)
            strokeColor = outline
            strokeWidth = density.toInt()
            binding.typeName.setTextColor(textSecondary)
            binding.countUnit.setTextColor(textSecondary)
            binding.sub.setTextColor(textSecondary)
            binding.badge.backgroundTintList = android.content.res.ColorStateList.valueOf(surfaceContainer)
            binding.badge.setTextColor(textSecondary)
        }
        binding.count.setTextColor(textPrimary)
    }
}
