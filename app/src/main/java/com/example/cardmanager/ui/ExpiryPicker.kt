package com.example.cardmanager.ui

import androidx.fragment.app.Fragment
import com.example.cardmanager.R
import com.example.cardmanager.util.CardExpiry
import com.example.cardmanager.util.Formatters
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.util.Calendar
import com.example.cardmanager.util.ExpiryText

object ExpiryPicker {
    fun show(fragment: Fragment, current: Long?, onPicked: (Long?) -> Unit) {
        if (!fragment.isAdded) return
        val context = fragment.requireContext()
        val layout = android.widget.LinearLayout(context).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            val pad = (24 * resources.displayMetrics.density).toInt()
            setPadding(pad, 0, pad, 0)
        }
        val input = android.widget.EditText(context).apply {
            hint = "到期 2026/12/5 13:29:05"
            contentDescription = "粘贴到期时间"
            inputType = android.text.InputType.TYPE_CLASS_TEXT
            importantForAutofill = android.view.View.IMPORTANT_FOR_AUTOFILL_NO
            setText(current?.let { ExpiryText.format(it) }.orEmpty())
            setSelection(text.length)
        }
        layout.addView(input)
        val unlimited = com.google.android.material.button.MaterialButton(context, null,
            com.google.android.material.R.attr.borderlessButtonStyle).apply { text = "不设有效期" }
        layout.addView(unlimited)
        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle("设置固定到期时间")
            .setMessage("可直接粘贴「到期 2026/12/5 13:29:05」，精确到秒。")
            .setView(layout)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton("确定", null)
            .setNeutralButton("日历选择") { _, _ ->
                val selected = Calendar.getInstance().apply {
                    timeInMillis = current?.takeIf { it > System.currentTimeMillis() }
                        ?: System.currentTimeMillis() + 86_400_000
                }
                android.app.DatePickerDialog(fragment.requireContext(), { _, year, month, day ->
                    if (!fragment.isAdded) return@DatePickerDialog
                    android.app.TimePickerDialog(fragment.requireContext(), { _, hour, minute ->
                        selected.set(year, month, day, hour, minute, 0)
                        selected.set(Calendar.MILLISECOND, 0)
                        if (!fragment.isAdded) return@TimePickerDialog
                        if (CardExpiry.isExpired(selected.timeInMillis)) {
                            MaterialAlertDialogBuilder(fragment.requireContext())
                                .setMessage("到期时间必须晚于现在。").setNegativeButton(R.string.cancel, null)
                                .setPositiveButton("重新选择") { _, _ -> show(fragment, current, onPicked) }.show()
                        } else onPicked(selected.timeInMillis)
                    }, selected.get(Calendar.HOUR_OF_DAY), selected.get(Calendar.MINUTE), true).show()
                }, selected.get(Calendar.YEAR), selected.get(Calendar.MONTH), selected.get(Calendar.DAY_OF_MONTH))
                    .apply { datePicker.minDate = System.currentTimeMillis() }.show()
            }.create()
        unlimited.setOnClickListener { onPicked(null); dialog.dismiss() }
        dialog.setOnShowListener {
            dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val timestamp = try { ExpiryText.parse(input.text.toString()) }
                catch (e: IllegalArgumentException) {
                    input.error = e.message
                    return@setOnClickListener
                }
                if (CardExpiry.isExpired(timestamp)) {
                    input.error = "到期时间必须晚于现在"
                } else {
                    onPicked(timestamp)
                    dialog.dismiss()
                }
            }
        }
        dialog.show()
    }
}
