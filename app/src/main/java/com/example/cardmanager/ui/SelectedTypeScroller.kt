package com.example.cardmanager.ui

import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import androidx.core.view.doOnLayout

/** Keeps a selected type visible without fighting manual scrolling on routine refreshes. */
class SelectedTypeScroller(
    private val scroll: HorizontalScrollView,
    private val row: LinearLayout
) {
    private var lastKey: String? = null
    private var lastOrder: List<String> = emptyList()
    private var requestVersion = 0L

    /**
     * Call after rendering children whose tags are their type keys. Selection/order changes
     * reveal automatically; use [force] when returning to this page. Keep existing children
 * on ordinary data refreshes so the scroll view retains its position. Use padding
 * rather than external margins on the content row: Android clamps scrolling to
 * the content width and may not expose external margins.
     */
    fun reveal(key: String, order: List<String>, force: Boolean = false) {
        if (!force && key == lastKey && order == lastOrder) return
        lastKey = key
        lastOrder = order.toList()
        val version = ++requestVersion

        row.doOnLayout {
            scroll.doOnLayout {
                // A row rebuild requests layout. Read coordinates only after the entire
                // traversal, and let a newer selection invalidate this queued request.
                scroll.post {
                    if (version != requestVersion || !scroll.isAttachedToWindow) return@post
                    val child = (0 until row.childCount).asSequence()
                        .map(row::getChildAt).firstOrNull { it.tag == key } ?: return@post
                    val viewportWidth = scroll.width - scroll.paddingLeft - scroll.paddingRight
                    if (viewportWidth <= 0 || child.width <= 0) return@post
                    val left = row.left + child.left
                    val right = row.left + child.right
                    val visibleLeft = scroll.scrollX + scroll.paddingLeft
                    val visibleRight = scroll.scrollX + scroll.width - scroll.paddingRight
                    val target = when {
                        child.width > viewportWidth -> left - scroll.paddingLeft
                        left < visibleLeft -> left - scroll.paddingLeft
                        right > visibleRight -> right - scroll.width + scroll.paddingRight
                        else -> return@post
                    }
                    val maxScroll = (row.right + scroll.paddingRight - scroll.width).coerceAtLeast(0)
                    scroll.scrollTo(target.coerceIn(0, maxScroll), scroll.scrollY)
                }
            }
        }
    }
}
