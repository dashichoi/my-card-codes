package com.example.cardmanager.ui.adapter

import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.example.cardmanager.R
import com.example.cardmanager.util.ImageStore
import com.google.android.material.button.MaterialButton

class ImageGalleryAdapter(
    private val store: ImageStore,
    private val onOpen: (String) -> Unit,
    private val onOcr: (String) -> Unit,
    private val onCopy: (String) -> Unit,
    private val onRemove: ((String) -> Unit)? = null
) : RecyclerView.Adapter<ImageGalleryAdapter.Holder>() {
    private var images = emptyList<String>()
    fun submit(names: List<String>) { images = names.toList(); notifyDataSetChanged() }
    class Holder(val layout: LinearLayout, val image: ImageView, val more: MaterialButton) : RecyclerView.ViewHolder(layout)
    override fun getItemCount() = images.size
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val context = parent.context
        val density = context.resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        val layout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = RecyclerView.LayoutParams(dp(144), ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        val image = ImageView(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(136), dp(120))
            scaleType = ImageView.ScaleType.CENTER_CROP
            setBackgroundResource(R.drawable.bg_quick_thumb)
            clipToOutline = true
        }
        val more = MaterialButton(context, null, com.google.android.material.R.attr.borderlessButtonStyle).apply {
            layoutParams = LinearLayout.LayoutParams(dp(136), dp(48))
            textSize = 12f
            setPadding(0, 0, 0, 0)
        }
        layout.addView(image); layout.addView(more)
        return Holder(layout, image, more)
    }
    override fun onBindViewHolder(holder: Holder, position: Int) {
        val name = images[position]
        holder.image.contentDescription = holder.itemView.context.getString(R.string.quick_image_number, position + 1)
        holder.image.load(store.file(name))
        holder.image.setOnClickListener { onOpen(name) }
        holder.more.text = holder.itemView.context.getString(R.string.quick_image_more, position + 1)
        holder.more.setOnClickListener { anchor ->
            PopupMenu(anchor.context, anchor).apply {
                menu.add(0, 1, 0, R.string.quick_image_copy)
                menu.add(0, 2, 1, R.string.quick_image_ocr)
                if (onRemove != null) menu.add(0, 3, 2, R.string.quick_image_remove)
                setOnMenuItemClickListener {
                    when (it.itemId) { 1 -> onCopy(name); 2 -> onOcr(name); 3 -> onRemove?.invoke(name) }
                    true
                }
            }.show()
        }
    }
}
