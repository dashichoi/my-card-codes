package com.example.cardmanager.ui.adapter

import android.graphics.Canvas
import android.graphics.Paint
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.graphics.drawable.DrawableCompat
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import com.example.cardmanager.R
import com.example.cardmanager.data.QuickSnippet
import com.google.android.material.color.MaterialColors

/** Physical left swipe only; the editor also provides deletion for accessibility. */
class QuickSnippetSwipeCallback(
    private val adapter: QuickSnippetAdapter,
    private val onDelete: (QuickSnippet) -> Unit
) : ItemTouchHelper.SimpleCallback(0, ItemTouchHelper.LEFT) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onMove(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder,
                        target: RecyclerView.ViewHolder) = false

    override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {
        val position = viewHolder.bindingAdapterPosition
        val snippet = adapter.currentList.getOrNull(position) ?: return
        // The fragment resets the swipe helper when confirmation closes, even with item animations disabled.
        onDelete(snippet)
    }

    override fun onChildDraw(c: Canvas, recyclerView: RecyclerView,
                             viewHolder: RecyclerView.ViewHolder, dX: Float, dY: Float,
                             actionState: Int, isCurrentlyActive: Boolean) {
        if (dX < 0 && actionState == ItemTouchHelper.ACTION_STATE_SWIPE) {
            val view = viewHolder.itemView
            val density = view.resources.displayMetrics.density
            paint.color = MaterialColors.getColor(view, com.google.android.material.R.attr.colorError)
            c.save()
            c.clipRect(view.right + dX, view.top.toFloat(), view.right.toFloat(), view.bottom.toFloat())
            c.drawRoundRect(view.left.toFloat(), view.top.toFloat(), view.right.toFloat(),
                view.bottom.toFloat(), 16 * density, 16 * density, paint)
            val icon = AppCompatResources.getDrawable(view.context, R.drawable.ic_delete)?.mutate()
            if (icon != null) {
                DrawableCompat.setTint(icon,
                    MaterialColors.getColor(view, com.google.android.material.R.attr.colorOnError))
                val size = (24 * density).toInt()
                val right = view.right - (24 * density).toInt()
                val top = view.top + (view.height - size) / 2
                icon.setBounds(right - size, top, right, top + size)
                icon.draw(c)
            }
            c.restore()
        }
        super.onChildDraw(c, recyclerView, viewHolder, dX, dY, actionState, isCurrentlyActive)
    }
}
