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
            // 点卡片外的空白处关闭
            setCanceledOnTouchOutside(true)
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
        val target = heightPx.coerceIn(minCardHeight(), maxCardHeight())
        val root = view ?: return
        val lp = cardParams(root)
        lp.height = target
        root.layoutParams = lp
        revealCard()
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

    /** 高度确定之前先隐藏，避免「先撑到最大再缩回内容高度」的跳动。 */
    private var revealDone = false

    private fun revealCard() {
        if (revealDone) return
        revealDone = true
        view?.animate()?.alpha(1f)?.setDuration(120)?.start()
    }

    /** 卡片本身用固定宽度 + 居中；窗口保持全屏，这样点四周空白能落到弹窗上并触发关闭。 */
    private fun cardParams(root: View): android.widget.FrameLayout.LayoutParams =
        (root.layoutParams as? android.widget.FrameLayout.LayoutParams)
            ?: android.widget.FrameLayout.LayoutParams(
                cardWidth(), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER)

    override fun onStart() {
        super.onStart()
        dialog?.window?.let { window ->
            WindowCompat.setDecorFitsSystemWindows(window, false)
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            window.setGravity(Gravity.CENTER)
            window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            window.setDimAmount(0.45f)
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            val root = view
            if (root != null) {
                root.setBackgroundResource(R.drawable.bg_dialog_card)
                root.clipToOutline = true
                root.alpha = 0f
                val lp = cardParams(root)
                lp.width = cardWidth()
                lp.gravity = Gravity.CENTER
                lp.height = if (cardFillHeight) minCardHeight() else ViewGroup.LayoutParams.WRAP_CONTENT
                root.layoutParams = lp
                if (cardFillHeight) {
                    root.postDelayed({ revealCard() }, 600)
                } else {
                    root.post {
                        val measured = root.height
                        if (measured > 0) {
                            lp.height = measured.coerceIn(minCardHeight(), maxCardHeight())
                            root.layoutParams = lp
                        }
                        revealCard()
                    }
                }
                // 窗口是整屏的，点卡片外的容器区域即关闭（系统 canceledOnTouchOutside 在全屏窗口下不生效）
                (root.parent as? View)?.let { container ->
                    container.isClickable = true
                    container.setOnClickListener { requestClose() }
                }
            }
        }
        view?.let { ViewCompat.requestApplyInsets(it) }
    }
}
