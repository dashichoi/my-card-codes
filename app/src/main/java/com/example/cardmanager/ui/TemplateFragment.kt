package com.example.cardmanager.ui

import android.graphics.Typeface
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.cardmanager.CardManagerApp
import com.example.cardmanager.MainActivity
import com.example.cardmanager.R
import com.example.cardmanager.data.CardTemplate
import com.example.cardmanager.data.CardTypeEntity
import com.example.cardmanager.databinding.FragmentTemplateBinding
import com.example.cardmanager.util.Defaults
import com.example.cardmanager.util.TemplatePolicy
import com.example.cardmanager.util.TemplateRenderer
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.tabs.TabLayout
import com.google.gson.Gson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** Shared-first settings; raw overrides are retained when a field follows shared content. */
class TemplateFragment : Fragment(R.layout.fragment_template) {
    private var _binding: FragmentTemplateBinding? = null
    private val binding get() = _binding!!
    private val repository get() = (requireActivity().application as CardManagerApp).repository
    private var types = emptyList<CardTypeEntity>()
    private var rows = emptyList<CardTemplate>()
    private var editing = TemplatePolicy.SHARED
    private var baseTemplate: CardTemplate? = null
    private var pendingDraft: CardTemplate? = null
    private var fields = emptyList<FieldEditor>()
    private var typeTab = false
    private var syncing = false
    private var busy = false
    private var pendingBodyResult: Bundle? = null
    private val shared get() = rows.firstOrNull { it.type == TemplatePolicy.SHARED }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        _binding = FragmentTemplateBinding.bind(view)
        savedInstanceState?.let {
            editing = it.getString("editing") ?: TemplatePolicy.SHARED
            typeTab = it.getBoolean("types")
            baseTemplate = it.getString("baseTemplate")?.let { json -> Gson().fromJson(json, CardTemplate::class.java) }
            pendingDraft = it.getString("draft")?.let { json -> Gson().fromJson(json, CardTemplate::class.java) }
        }
        binding.templateTabs.apply {
            addTab(newTab().setText("通用模板")); addTab(newTab().setText("类型单独设置"))
            addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
                override fun onTabSelected(tab: TabLayout.Tab) {
                    if (syncing) return
                    navigate { typeTab = tab.position == 1; editing = if (typeTab) "" else TemplatePolicy.SHARED; baseTemplate = null; render() }
                    syncTabs()
                }
                override fun onTabUnselected(tab: TabLayout.Tab) {}
                override fun onTabReselected(tab: TabLayout.Tab) {
                    if (!syncing && tab.position == 1 && editing.isNotEmpty()) navigate { editing = ""; baseTemplate = null; render() }
                }
            })
        }
        binding.btnSave.setOnClickListener { confirmSave() }
        childFragmentManager.setFragmentResultListener(TemplateBodyEditorDialog.RESULT, viewLifecycleOwner) { _, result ->
            pendingBodyResult = result
            applyBodyResult()
        }
        binding.btnPreview.setOnClickListener { preview() }
        binding.btnMore.setOnClickListener { anchor ->
            PopupMenu(requireContext(), anchor).apply {
                menu.add("类型管理").setOnMenuItemClickListener { (activity as? MainActivity)?.showTypeManagerDialog(); true }
                menu.add("数据与备份").setOnMenuItemClickListener { (activity as? MainActivity)?.showBackupDialog(); true }
            }.show()
        }
        viewLifecycleOwner.lifecycleScope.launch {
            var firstEmission = true
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(repository.observeTypes(), repository.observeTemplateSettings()) { t, r -> t to r }.collect { (t, r) ->
                    val first = firstEmission
                    firstEmission = false
                    val changed = types != t || rows != r
                    types = t; rows = r
                    if (first || (changed && baseTemplate == null)) {
                        val restore = pendingDraft; pendingDraft = null; render(restore)
                    }
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("editing", editing); outState.putBoolean("types", typeTab)
        baseTemplate?.let { outState.putString("baseTemplate", Gson().toJson(it)) }
        draft()?.let { outState.putString("draft", Gson().toJson(it)) }
        super.onSaveInstanceState(outState)
    }
    override fun onDestroyView() {
        pendingDraft = draft(); fields = emptyList(); _binding = null
        super.onDestroyView()
    }
    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        if (hidden) _binding?.root?.let { root ->
            root.findFocus()?.clearFocus()
            (context?.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager)
                ?.hideSoftInputFromWindow(root.windowToken, 0)
        }
    }
    fun switchType(type: String) {
        if (_binding == null) { typeTab = true; editing = type; return }
        navigate { typeTab = true; editing = type; baseTemplate = null; render() }
    }
    private fun syncTabs() {
        syncing = true; binding.templateTabs.getTabAt(if (typeTab) 1 else 0)?.select(); syncing = false
    }
    private fun render(restored: CardTemplate? = null) {
        if (_binding == null) return
        syncTabs(); fields = emptyList()
        val body = binding.templateBody
        body.removeAllViews(); binding.editorScroll.scrollTo(0, 0); binding.editorActions.isVisible = false
        if (typeTab && editing.isEmpty()) { renderTypes(body); return }
        val value = restored ?: rows.firstOrNull { it.type == editing }
        if (value == null && editing == TemplatePolicy.SHARED) {
            baseTemplate = null
            body.addView(label("一次设置，统一生效", 24f, true))
            body.addView(label("选一份现有模板作为通用模板。旧类型保持原样，未经确认不会更改。", 14f, secondary = true))
            body.addView(button("选择现有模板", true) { chooseSource() })
            body.addView(button("使用默认模板开始") {
                val initial = Defaults.template(TemplatePolicy.SHARED, "通用").copy(name = "通用模板")
                baseTemplate = initial; renderEditor(initial)
            })
            return
        }
        if (value == null) { editing = ""; baseTemplate = null; render(); return }
        if (restored == null || baseTemplate == null) baseTemplate = value
        renderEditor(value)
    }
    private fun renderEditor(value: CardTemplate) {
        val body = binding.templateBody
        body.removeAllViews()
        val common = editing == TemplatePolicy.SHARED
        if (!common) body.addView(button("‹ 返回类型列表") { navigate { editing = ""; baseTemplate = null; render() } })
        body.addView(label(if (common) "一份模板，统一管理" else types.firstOrNull { it.key == editing }?.name ?: editing, 23f, true))
        val count = rows.count { it.type != TemplatePolicy.SHARED && (it.inheritContent || it.inheritTutorial || it.inheritDisclaimer) }
        body.addView(label(if (common) "$count 个类型正在跟随 · 单独设置的项目不受影响" else if (shared == null) "保留原设置。先保存通用模板，即可开启跟随。" else "关闭「单独设置」即可跟随通用模板。", 13f, secondary = true))
        if (common && shared != null) body.addView(button("管理适用类型  ›") { navigate { typeTab = true; editing = ""; baseTemplate = null; render() } })
        fields = listOf(
            FieldEditor("文案内容", value.content, shared?.content, value.inheritContent, common, true),
            FieldEditor("教程链接", value.tutorialUrl, shared?.tutorialUrl, value.inheritTutorial, common, false),
            FieldEditor("免责声明", value.disclaimer, shared?.disclaimer, value.inheritDisclaimer, common, true)
        )
        body.addView(fields[0].card)
        body.addView(fields[1].card); body.addView(fields[2].card)
        body.addView(label("预览使用示例卡密，不扣库存。已生成的发货记录保持原文。", 12f, secondary = true))
        binding.editorActions.isVisible = true
        binding.btnSave.text = if (common) "保存通用模板" else "保存类型设置"
        applyBodyResult()
        refreshBodyPreview()
    }
    private fun applyBodyResult() {
        val result = pendingBodyResult ?: return
        if (fields.size != 3) return
        pendingBodyResult = null
        if (result.getString("scope") != editing || fields[0].following) return
        fields[0].input.setText(result.getString("content"))
        refreshBodyPreview()
        message("文案草稿已更新，保存模板后才生效")
    }
    private fun refreshBodyPreview() {
        val value = draft() ?: return
        val sample = TemplateRenderer.render(TemplatePolicy.resolve(value, shared), "ABCD-1234-EFGH").fullText
        fields.firstOrNull()?.showSample(sample)
    }
    private fun renderTypes(body: LinearLayout) {
        body.addView(label("通用为主，特殊另设", 23f, true))
        body.addView(label("正文、教程链接和免责声明，都可分别跟随或单独设置。", 13f, secondary = true))
        if (shared == null) body.addView(button("先设置通用模板  ›", true) { typeTab = false; editing = TemplatePolicy.SHARED; render() })
        else body.addView(button("批量设为跟随通用", true) { chooseFollowers() })
        types.forEach { type ->
            val row = rows.firstOrNull { it.type == type.key }
            val own = row?.let { listOfNotNull(if (!it.inheritContent) "正文" else null, if (!it.inheritTutorial) "链接" else null, if (!it.inheritDisclaimer) "声明" else null) }.orEmpty()
            val summary = if (own.isEmpty()) "全部跟随通用" else "单独设置：${own.joinToString("、")}"
            val inside = column().apply { addView(label(type.name + "   ›", 17f, true)); addView(label(summary, 13f, secondary = true)) }
            body.addView(card(inside).apply {
                isClickable = true; isFocusable = true; contentDescription = "${type.name}，$summary，编辑"
                setOnClickListener { if (!busy) { editing = type.key; baseTemplate = null; render() } }
            })
        }
    }
    private inner class FieldEditor(title: String, raw: String, private val inherited: String?, follow: Boolean, common: Boolean, multiline: Boolean) {
        private val isBody = title == "文案内容"
        private var ownValue = raw
        var following = follow && !common
            private set
        val input = EditText(requireContext()).apply {
            setText(if (following) inherited ?: raw else raw); textSize = 15f
            setTextColor(color(R.color.text_primary)); setHintTextColor(color(R.color.text_tertiary))
            hint = if (title == "文案内容") "输入文案，使用 {card_code} 插入卡密" else "可留空"
            inputType = if (multiline) InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE else InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            minHeight = dp(if (title == "文案内容") 150 else if (multiline) 80 else 52)
            gravity = android.view.Gravity.TOP or android.view.Gravity.START
            setPadding(dp(12), dp(12), dp(12), dp(12)); setBackgroundResource(R.drawable.bg_input)
            isEnabled = !following; alpha = if (following) 0.65f else 1f
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO; contentDescription = title
        }
        private val status = label(if (following) "跟随通用 · 通用修改后自动生效" else if (common) "统一内容" else "单独设置 · 不随通用修改", 12f, secondary = true)
        private val sample = label("", 16f)
        private val editAction = button("编辑文案") {
            if (!following && childFragmentManager.findFragmentByTag("template-body-editor") == null) {
                TemplateBodyEditorDialog.newInstance(rawValue(), editing).show(childFragmentManager, "template-body-editor")
            }
        }
        private val independentAction = button("改为单独设置") {
            MaterialAlertDialogBuilder(requireContext()).setTitle("改为单独设置正文？")
                .setMessage("将恢复此类型原先暂存的独立正文；完成修改并保存后才生效。")
                .setNegativeButton("取消", null).setPositiveButton("单独设置") { _, _ -> setFollowing(false) }.show()
        }
        private val followAction = button("恢复跟随通用") { confirmFollowing() }
        val card: MaterialCardView
        init {
            val inside = column()
            val header = LinearLayout(requireContext()).apply { gravity = android.view.Gravity.CENTER_VERTICAL }
            header.addView(label(if (isBody) "发货文案" else title, 16f, true), LinearLayout.LayoutParams(0, -2, 1f))
            if (!common && !isBody) header.addView(MaterialSwitch(requireContext()).apply {
                text = "单独设置"; textSize = 12f; minHeight = dp(48); isChecked = !following
                isEnabled = inherited != null; contentDescription = "$title 单独设置"
                var changing = false
                setOnCheckedChangeListener { _, checked ->
                    if (changing) return@setOnCheckedChangeListener
                    if (!checked) {
                        changing = true; isChecked = true; changing = false
                        MaterialAlertDialogBuilder(requireContext()).setTitle("$title 改为跟随通用？")
                            .setMessage("保存后使用通用内容。原单独设置暂存，重新开启后可继续编辑。")
                            .setNegativeButton("取消", null).setPositiveButton("跟随通用") { _, _ ->
                                changing = true; isChecked = false; changing = false; setFollowing(true)
                            }.show()
                    } else setFollowing(false)
                }
            })
            inside.addView(header); inside.addView(status)
            if (isBody) {
                sample.apply {
                    id = R.id.templateBodySample
                    setPadding(dp(14), dp(14), dp(14), dp(14))
                    setBackgroundResource(R.drawable.bg_template_preview)
                    isFocusable = false; isClickable = false; isLongClickable = false
                }
                inside.addView(sample)
                inside.addView(label("示例卡密，仅供预览；实际发货时自动填入对应卡密。", 12f, secondary = true))
                inside.addView(editAction); inside.addView(independentAction); inside.addView(followAction)
                status.text = if (following) "只读预览 · 正文跟随通用模板" else "只读预览 · 点「编辑文案」修改"
                editAction.id = R.id.templateBodyEdit
                editAction.isVisible = !following
                independentAction.isVisible = following
                followAction.isVisible = !common && !following && inherited != null
            } else {
                inside.addView(label(if (title == "教程链接") "使用方法的网址；在文案中插入「教程链接」后自动带入。" else "发货时附带的提醒；在文案中插入「免责声明」后自动带入。", 12f, secondary = true))
                inside.addView(input, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
            }
            input.doAfterTextChanged { refreshBodyPreview() }
            card = card(inside)
        }
        private fun confirmFollowing() {
            MaterialAlertDialogBuilder(requireContext()).setTitle("正文改为跟随通用？")
                .setMessage("保存后使用通用正文，原独立正文仍会暂存。")
                .setNegativeButton("取消", null).setPositiveButton("跟随通用") { _, _ -> setFollowing(true) }.show()
        }
        private fun setFollowing(follow: Boolean) {
            if (!following) ownValue = input.text.toString()
            following = follow; input.setText(if (follow) inherited ?: ownValue else ownValue)
            input.isEnabled = !follow; input.alpha = if (follow) 0.65f else 1f
            status.text = if (follow) "跟随通用 · 通用修改后自动生效" else "单独设置 · 不随通用修改"
            if (isBody) {
                status.text = if (follow) "只读预览 · 正文跟随通用模板" else "只读预览 · 点「编辑文案」修改"
                editAction.isVisible = !follow; independentAction.isVisible = follow
                followAction.isVisible = !follow && inherited != null
            }
            refreshBodyPreview()
        }
        fun showSample(text: String) { if (isBody) sample.text = text }
        fun rawValue() = if (following) ownValue else input.text.toString()
    }
    private fun draft(): CardTemplate? {
        val base = baseTemplate ?: return null
        if (fields.size != 3) return pendingDraft
        return base.copy(content = fields[0].rawValue(), tutorialUrl = fields[1].rawValue(), disclaimer = fields[2].rawValue(),
            inheritContent = fields[0].following, inheritTutorial = fields[1].following, inheritDisclaimer = fields[2].following)
    }
    private fun dirty() = draft()?.let { it != baseTemplate || (it.type == TemplatePolicy.SHARED && shared == null) } ?: false
    private fun navigate(action: () -> Unit) {
        if (busy) { message("正在保存，请稍候"); return }
        if (!dirty()) { action(); return }
        MaterialAlertDialogBuilder(requireContext()).setTitle("有尚未保存的修改")
            .setMessage("保存后再离开，或放弃本次修改。")
            .setPositiveButton("保存并继续") { _, _ -> save(action) }
            .setNegativeButton("放弃修改") { _, _ -> action() }
            .setNeutralButton("继续编辑", null).show()
    }
    private fun confirmSave() {
        if (draft() == null) return
        val count = rows.count { it.type != TemplatePolicy.SHARED && (it.inheritContent || it.inheritTutorial || it.inheritDisclaimer) }
        MaterialAlertDialogBuilder(requireContext()).setTitle(if (editing == TemplatePolicy.SHARED) "保存通用模板？" else "保存类型设置？")
            .setMessage(if (editing == TemplatePolicy.SHARED) "影响 $count 个跟随类型的对应项目。单独设置及历史发货文案不变。" else "只影响此类型今后生成的文案，已有发货记录不变。")
            .setNegativeButton("取消", null).setPositiveButton("确认保存") { _, _ -> save() }.show()
    }
    private fun save(after: () -> Unit = {}) {
        val value = draft() ?: return
        if (busy) return
        setBusy(true)
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                repository.saveTemplateSettings(value)
                val saved = repository.rawTemplate(value.type)!!
                rows = rows.filterNot { it.type == value.type } + saved; baseTemplate = saved
                message("已保存"); setBusy(false); after()
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { message(e.message ?: "保存失败，修改仍保留，请重试") }
            finally { if (_binding != null) setBusy(false) }
        }
    }
    private fun preview() {
        val value = draft() ?: return
        val result = TemplateRenderer.render(TemplatePolicy.resolve(value, shared), "ABCD-1234-EFGH").fullText
        val text = TextView(requireContext()).apply { this.text = result; textSize = 16f; setPadding(dp(24), dp(12), dp(24), dp(12)); setTextIsSelectable(true) }
        MaterialAlertDialogBuilder(requireContext()).setTitle("实际发货效果 · 示例卡密")
            .setView(android.widget.ScrollView(requireContext()).apply { addView(text) }).setPositiveButton("返回编辑", null).show()
    }
    private fun chooseSource() {
        MaterialAlertDialogBuilder(requireContext()).setTitle("选择通用模板的来源")
            .setItems(types.map { it.name }.toTypedArray()) { _, which ->
                val source = rows.firstOrNull { it.type == types[which].key } ?: return@setItems
                val value = TemplatePolicy.resolve(source, shared).copy(type = TemplatePolicy.SHARED, name = "通用模板",
                    inheritContent = false, inheritTutorial = false, inheritDisclaimer = false)
                baseTemplate = value; renderEditor(value)
            }.setNegativeButton("取消", null).show()
    }
    private fun chooseFollowers() {
        val selected = BooleanArray(types.size)
        val labels = types.map { type ->
            val effective = rows.firstOrNull { it.type == type.key }?.let { TemplatePolicy.resolve(it, shared) }
            val diff = listOfNotNull(if (effective?.content != shared?.content) "正文" else null,
                if (effective?.tutorialUrl != shared?.tutorialUrl) "链接" else null, if (effective?.disclaimer != shared?.disclaimer) "声明" else null)
            type.name + if (diff.isEmpty()) " · 内容相同" else " · 差异：${diff.joinToString("、")}"
        }.toTypedArray()
        MaterialAlertDialogBuilder(requireContext()).setTitle("选择跟随通用的类型")
            .setMultiChoiceItems(labels, selected) { _, index, checked -> selected[index] = checked }
            .setNegativeButton("取消", null).setPositiveButton("下一步") { _, _ ->
                val keys = types.filterIndexed { i, _ -> selected[i] }.map { it.key }
                if (keys.isEmpty()) return@setPositiveButton
                MaterialAlertDialogBuilder(requireContext()).setTitle("确认统一 ${keys.size} 个类型？")
                    .setMessage("选中类型的正文、链接和声明全部跟随通用。存在差异的项目也使用通用版本。原单独设置暂存，历史发货记录不变。")
                    .setNegativeButton("取消", null).setPositiveButton("确认跟随") { _, _ ->
                        setBusy(true)
                        viewLifecycleOwner.lifecycleScope.launch {
                            try {
                                repository.followSharedTemplate(keys)
                                rows = rows.map { if (it.type in keys) it.copy(inheritContent = true, inheritTutorial = true, inheritDisclaimer = true) else it }
                                baseTemplate = null; message("已统一设置"); render()
                            } catch (e: CancellationException) { throw e }
                            catch (e: Exception) { message(e.message ?: "设置失败，请重试") }
                            finally { if (_binding != null) setBusy(false) }
                        }
                    }.show()
            }.show()
    }
    private fun setBusy(value: Boolean) {
        busy = value; binding.btnSave.isEnabled = !value; binding.btnPreview.isEnabled = !value
    }
    private fun dp(value: Int) = (resources.displayMetrics.density * value).toInt()
    private fun color(id: Int) = ContextCompat.getColor(requireContext(), id)
    private fun column() = LinearLayout(requireContext()).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(8), dp(16), dp(16)) }
    private fun card(inside: LinearLayout) = MaterialCardView(requireContext()).apply {
        radius = dp(16).toFloat(); cardElevation = 0f; strokeWidth = dp(1); strokeColor = color(R.color.outline)
        setCardBackgroundColor(color(R.color.surface_card)); layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) }; addView(inside)
    }
    private fun label(value: String, size: Float, bold: Boolean = false, secondary: Boolean = false) = TextView(requireContext()).apply {
        text = value; textSize = size; setTextColor(color(if (secondary) R.color.text_secondary else R.color.text_primary))
        if (bold) setTypeface(typeface, Typeface.BOLD)
        setLineSpacing(dp(3).toFloat(), 1f); layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8); bottomMargin = dp(4) }
    }
    private fun button(title: String, primary: Boolean = false, click: () -> Unit) = MaterialButton(requireContext(), null,
        if (primary) com.google.android.material.R.attr.materialButtonStyle else com.google.android.material.R.attr.borderlessButtonStyle).apply {
        text = title; isAllCaps = false; minHeight = dp(48); layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
        setOnClickListener { if (!busy) click() }
    }
    private fun message(text: String) { (activity as? MainActivity)?.showMessage(text) }
}
