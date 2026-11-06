package com.example.cardmanager.ui.view

import android.content.Context
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.example.cardmanager.R
import com.google.android.material.card.MaterialCardView

/** Single current type, not a horizontal menu. Both business pages share the same control. */
class CurrentTypeView @JvmOverloads constructor(context:Context,attrs:AttributeSet?=null):MaterialCardView(context,attrs) {
    private val d=resources.displayMetrics.density
    private val compact=resources.configuration.let {
        it.orientation==android.content.res.Configuration.ORIENTATION_LANDSCAPE || (it.screenHeightDp<650&&it.fontScale>1.15f)
    }
    private val name=TextView(context).apply {
        id=R.id.currentTypeName; textSize=22f;setTypeface(typeface,Typeface.BOLD)
        setTextColor(ContextCompat.getColor(context,R.color.text_primary))
        maxLines=if(compact)1 else 2;ellipsize=android.text.TextUtils.TruncateAt.END
        if(compact)textSize=18f
    }
    private val count=TextView(context).apply {
        id=R.id.currentTypeCount;textSize=12f;gravity=Gravity.END
        setTextColor(ContextCompat.getColor(context,R.color.text_secondary))
    }
    init {
        radius=16*d;cardElevation=0f;strokeWidth=d.toInt().coerceAtLeast(1)
        strokeColor=ContextCompat.getColor(context,R.color.outline)
        setCardBackgroundColor(ContextCompat.getColor(context,R.color.surface_card))
        isClickable=true;isFocusable=true;minimumHeight=((if(compact)48 else 88)*d).toInt()
        val row=LinearLayout(context).apply {
            gravity=Gravity.CENTER_VERTICAL;orientation=LinearLayout.HORIZONTAL
            val vertical=if(compact)4 else 14
            setPadding((16*d).toInt(),(vertical*d).toInt(),(16*d).toInt(),(vertical*d).toInt())
        }
        row.addView(LinearLayout(context).apply {
            orientation=LinearLayout.VERTICAL
            addView(TextView(context).apply {
                text="当前类型";textSize=12f
                if(compact)visibility=GONE
                setTextColor(ContextCompat.getColor(context,R.color.text_secondary))
            })
            addView(name,LinearLayout.LayoutParams(-1,-2).apply { topMargin=(3*d).toInt() })
        },LinearLayout.LayoutParams(0,-2,1f))
        row.addView(LinearLayout(context).apply {
            orientation=LinearLayout.VERTICAL;gravity=Gravity.END
            addView(count)
            addView(TextView(context).apply {
                text="切换类型 ⌄";textSize=if(compact)12f else 14f
                setTextColor(ContextCompat.getColor(context,R.color.brand))
                setPadding(0,(4*d).toInt(),0,0)
            })
        },LinearLayout.LayoutParams(-2,-2).apply { marginStart=(12*d).toInt() })
        addView(row,LayoutParams(-1,-2))
    }
    fun bind(typeName:String,available:Int) {
        name.text=typeName.ifBlank { "请选择类型" }
        count.text="$available 张可用"
        contentDescription="当前类型，${name.text}，${count.text}，点击搜索并切换类型"
    }
}
