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

abstract class InventoryFullscreenDialog : DialogFragment() {
    protected var busy = false

    /** 大于 0 时改为底部半屏弹层，值为占屏高比例（例如 0.62f）。 */
    protected open val halfSheetRatio: Float = 0f

    /** true = 固定占屏 halfSheetRatio 高度（列表类）；false = 按内容自适应。 */
    protected open val halfSheetFillHeight: Boolean = false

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

    /** 半屏弹层按实际内容重新定高（列表条数变化时调用）。 */
    protected fun resizeHalfSheet(heightPx: Int) {
        if (halfSheetRatio <= 0f) return
        dialog?.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, heightPx)
    }

    /** 半屏弹层只需要底部安全区/输入法留白，顶部不加状态栏留白。 */
    protected fun applyBottomInsets(view: View) {
        ViewCompat.setOnApplyWindowInsetsListener(view) { root, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            root.setPadding(bars.left, 0, bars.right, maxOf(bars.bottom, ime.bottom))
            insets
        }
    }

    override fun onStart() {
        super.onStart()
        dialog?.window?.let { window ->
            WindowCompat.setDecorFitsSystemWindows(window, false)
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            if (halfSheetRatio > 0f) {
                val maxHeight = (resources.displayMetrics.heightPixels * halfSheetRatio).toInt()
                window.setGravity(Gravity.BOTTOM)
                if (halfSheetFillHeight) {
                    // 列表类：固定高度，内部列表自己滚动
                    window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, maxHeight)
                } else {
                    // 表单类：内容自适应高度；内容过高时按 halfSheetRatio 封顶
                    window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    val content = view
                    content?.post {
                        val measured = content.height
                        if (measured > 0 && measured < maxHeight) {
                            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, measured)
                        } else if (measured >= maxHeight) {
                            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, maxHeight)
                        }
                    }
                }
                window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
                window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                window.setDimAmount(0.45f)
                view?.setBackgroundResource(R.drawable.bg_sheet_top)
            } else {
                window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            }
        }
        view?.let { ViewCompat.requestApplyInsets(it) }
    }
}
