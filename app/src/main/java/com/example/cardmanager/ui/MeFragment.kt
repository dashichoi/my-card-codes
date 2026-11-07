package com.example.cardmanager.ui

import android.os.Bundle
import android.view.View
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.cardmanager.CardManagerApp
import com.example.cardmanager.MainActivity
import com.example.cardmanager.R
import com.example.cardmanager.data.CardStatus
import com.example.cardmanager.databinding.FragmentMeBinding
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** 我的：统计概览 + 数据类与偏好类入口，替代原先独立的记录 tab。 */
class MeFragment : Fragment(R.layout.fragment_me) {

    private var _binding: FragmentMeBinding? = null
    private val binding get() = _binding!!

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        _binding = FragmentMeBinding.bind(view)
        val host = requireActivity() as MainActivity

        binding.rowHistory.setOnClickListener { host.showHistory() }
        binding.rowTypes.setOnClickListener { host.showTypeManagerDialog() }
        binding.rowBackup.setOnClickListener { host.showBackupDialog() }
        binding.rowAppearance.setOnClickListener { host.showAppearanceDialog() }
        binding.rowAbout.setOnClickListener { host.showAbout() }

        binding.versionValue.text = runCatching {
            requireContext().packageManager.getPackageInfo(requireContext().packageName, 0).versionName
        }.getOrNull().orEmpty()

        val app = requireActivity().application as CardManagerApp
        val repository = app.repository

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(
                    repository.observeCounts(),
                    repository.observeActiveTypes(),
                    repository.observeShippedCount(),
                    repository.observeRecordCount()
                ) { counts, types, shipped, records ->
                    val stock = counts.filter { it.status == CardStatus.UNUSED }.sumOf { it.count }
                    val pending = counts.filter { it.status == CardStatus.GENERATED }.sumOf { it.count }
                    Triple(shipped to records, stock to pending, types.size)
                }.collect { (shippedRecords, stockPending, typeCount) ->
                    binding.statTotal.text = shippedRecords.first.toString()
                    binding.statStock.text = stockPending.first.toString()
                    binding.statPending.text = stockPending.second.toString()
                    binding.statTypes.text = typeCount.toString()
                    binding.historyCount.text = shippedRecords.second.toString()
                    binding.typeCount.text = typeCount.toString()
                    binding.appearanceValue.text = appearanceLabel(app.prefs.appearance)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        _binding?.appearanceValue?.text =
            appearanceLabel((requireActivity().application as CardManagerApp).prefs.appearance)
    }

    private fun appearanceLabel(mode: Int): String = getString(
        when (mode) {
            1 -> R.string.appearance_light
            2 -> R.string.appearance_dark
            else -> R.string.appearance_system
        }
    )

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}
