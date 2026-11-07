package com.example.cardmanager.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.CheckedTextView
import androidx.core.content.ContextCompat
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.cardmanager.CardManagerApp
import com.example.cardmanager.R
import com.example.cardmanager.data.CardStatus
import com.example.cardmanager.databinding.DialogTypePickerBinding
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class TypePickerDialog:InventoryFullscreenDialog() {
    private data class Choice(val key:String,val name:String,val available:Int)
    private var binding:DialogTypePickerBinding?=null
    private var choices=emptyList<Choice>()
    private var shown=emptyList<Choice>()
    /** 底部半屏列表弹层，和导入卡密的弹层风格保持一致。 */
    override val halfSheetRatio: Float = 0.66f
    override val halfSheetFillHeight: Boolean = true
    override fun onCreateView(inflater:LayoutInflater,container:ViewGroup?,state:Bundle?):View =
        DialogTypePickerBinding.inflate(inflater,container,false).also { binding=it }.root
    override fun onViewCreated(view:View,state:Bundle?) {
        applyBottomInsets(view)
        val b=binding!!
        b.typePickerClose.setOnClickListener { requestClose() }
        b.typeSearchInput.setText(state?.getString("query").orEmpty())
        b.typeSearchInput.doAfterTextChanged { renderList() }
        b.typeChoiceList.setOnItemClickListener { _,_,position,_->shown.getOrNull(position)?.let { choose(it) } }
        val repo=(requireActivity().application as CardManagerApp).repository
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(repo.observeTypes(),repo.observeCounts()) { types,counts->
                    types.map { type->Choice(type.key,type.name,counts.firstOrNull { it.type==type.key&&it.status==CardStatus.UNUSED }?.count ?: 0) }
                        .sortedByDescending { it.available>0 }
                }.collect { choices=it;renderList() }
            }
        }
    }
    private fun renderList() {
        val b=binding?:return
        val query=b.typeSearchInput.text.toString().trim()
        shown=choices.filter { it.name.contains(query,true) }
        b.typePickerHint.text=if(shown.isEmpty()) "没有匹配的类型，试试其他关键词" else "${shown.size} 个类型 · 有库存优先 · 切换类型不会取出卡密"
        b.typeChoiceList.adapter=object:ArrayAdapter<Choice>(requireContext(),android.R.layout.simple_list_item_single_choice,shown) {
            override fun getView(position:Int,recycled:View?,parent:ViewGroup):View {
                val row=super.getView(position,recycled,parent) as CheckedTextView
                val item=getItem(position)!!
                val text="${item.name}\n${item.available} 张可用"
                row.text=android.text.SpannableString(text).apply {
                    val split=text.indexOf('\n')
                    setSpan(android.text.style.StyleSpan(android.graphics.Typeface.BOLD),0,split,android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    setSpan(android.text.style.RelativeSizeSpan(0.7f),split,text.length,android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    setSpan(android.text.style.ForegroundColorSpan(ContextCompat.getColor(context,R.color.text_secondary)),split,text.length,android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                row.textSize=18f;row.isSingleLine=false;row.maxLines=4
                row.minHeight=(76*resources.displayMetrics.density).toInt()
                row.setTextColor(ContextCompat.getColor(context,R.color.text_primary))
                return row
            }
        }
        b.typeChoiceList.clearChoices()
        val selected=shown.indexOfFirst { it.key==requireArguments().getString("selected") }
        if(selected>=0)b.typeChoiceList.setItemChecked(selected,true)
        syncSheetHeight()
    }
    /** 弹层高度跟着类型条数走：少时紧凑，多时最高占屏 66%。 */
    private fun syncSheetHeight() {
        val density = resources.displayMetrics.density
        val header = (150 * density).toInt()
        val row = (76 * density).toInt()
        val max = (resources.displayMetrics.heightPixels * halfSheetRatio).toInt()
        val min = (300 * density).toInt()
        resizeHalfSheet((header + row * shown.size).coerceIn(min, max))
    }
    private fun choose(choice:Choice) {
        if(busy)return
        busy=true
        viewLifecycleOwner.lifecycleScope.launch {
            val repo=(requireActivity().application as CardManagerApp).repository
            try {
                if(repo.allTypes().any { it.key==choice.key&&!it.isArchived }) {
                    parentFragmentManager.setFragmentResult(RESULT,Bundle().apply { putString("type",choice.key) })
                    dismiss()
                } else binding?.typePickerHint?.text="类型已停用或删除，请重新选择"
            } catch(e:kotlinx.coroutines.CancellationException) { throw e }
            catch(e:Exception) { binding?.typePickerHint?.text="类型读取失败，请重试" }
            finally { busy=false }
        }
    }
    override fun onSaveInstanceState(state:Bundle) { state.putString("query",binding?.typeSearchInput?.text?.toString());super.onSaveInstanceState(state) }
    override fun onDestroyView() { binding=null;super.onDestroyView() }
    companion object {
        const val RESULT="type-picker-result"
        fun newInstance(selected:String)=TypePickerDialog().apply { arguments=Bundle().apply { putString("selected",selected) } }
    }
}
