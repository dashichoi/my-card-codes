package com.example.cardmanager.ui

import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.ComponentDialog
import androidx.activity.OnBackPressedCallback
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.DialogFragment
import com.example.cardmanager.R

/**
 * 库存类弹窗基类。
 *
 * 统一采用**居中卡片**：宽 = 屏宽 - 48dp，高按内容自适应并封顶（[cardMaxHeightRatio]），
 * 圆角 24dp、背景压暗。列表类弹窗（[cardFillHeight] = true）走固定高度，内部列表自己滚动。
 */
abstract class InventoryFullscreenDialog : DialogFragment() {
    protected var busy = false

    /** 卡片最高占屏比例。 */
    protected open val cardMaxHeightRatio: Float = 0.72f

    /** true = 固定占卡最大高度（列表类）；false = 按内容自适应。 */
    protected open val cardFillHeight: Boolean = false

    override fun getTheme() = R.style.Theme_CardManager_Editor
    protected open fun requestClose() { if (!busy) dismiss() }
    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog =
        ComponentDialog(requireContext(), theme).apply {
            setCanceledOnTouchOutside(false)
            onBackPressedDispatcher.addCallback(this@InventoryFullscreenDialog, object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() = requestClose()
            })
        }

    protected fun applyInsets(view: View) {
        ViewCompat.setOnApplyWindowInsetsListener(view) { root, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            root.setPadding(bars.left, bars.top, bars.right, maxOf(bars.bottom, ime.bottom))
            insets
        }
    }

    /** 居中卡片按内容高度重新定高（列表条数变化时调用）。 */
    protected fun resizeCard(heightPx: Int) {
        val max = maxCardHeight()
        dialog?.window?.setLayout(cardWidth(), heightPx.coerceIn(minCardHeight(), max))
    }

    private fun cardWidth(): Int {
        val dm = resources.displayMetrics
        return (dm.widthPixels - 48 * dm.density).toInt()
    }

    private fun maxCardHeight(): Int {
        val dm = resources.displayMetrics
        return (dm.heightPixels * cardMaxHeightRatio).toInt()
    }

    private fun minCardHeight(): Int = (200 * resources.displayMetrics.density).toInt()

    override fun onStart() {
        super.onStart()
        dialog?.window?.let { window ->
            WindowCompat.setDecorFitsSystemWindows(window, false)
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            val width = cardWidth()
            val maxHeight = maxCardHeight()
            window.setGravity(Gravity.CENTER)
            window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            window.setDimAmount(0.45f)
            view?.let {
                it.setBackgroundResource(R.drawable.bg_dialog_card)
                it.clipToOutline = true
            }
            if (cardFillHeight) {
                // 列表类：先按最大高度占位，数据到了再用 resizeCard 精确调整
                window.setLayout(width, maxHeight)
            } else {
                window.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT)
                val content = view
                content?.post {
                    val measured = content.height
                    if (measured > 0) window.setLayout(width, measured.coerceIn(minCardHeight(), maxHeight))
                }
            }
        }
        view?.let { ViewCompat.requestApplyInsets(it) }
    }
}
