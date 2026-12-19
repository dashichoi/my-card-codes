package com.example.cardmanager

import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.doOnLayout
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.example.cardmanager.data.AppDatabase
import com.example.cardmanager.data.CardTypeEntity
import com.example.cardmanager.databinding.ActivityMainBinding
import com.example.cardmanager.databinding.DialogTypeManagerBinding
import com.example.cardmanager.databinding.DialogRenameTypeBinding
import com.example.cardmanager.databinding.ItemTypeManagerBinding
import com.example.cardmanager.repository.BackupData
import com.example.cardmanager.ui.DeliverFragment
import com.example.cardmanager.ui.HistoryFragment
import com.example.cardmanager.ui.InventoryFragment
import com.example.cardmanager.ui.MeFragment
import com.example.cardmanager.ui.QuickCopyFragment
import com.example.cardmanager.ui.TemplateFragment
import com.example.cardmanager.ui.TypeManagerAdapter
import com.example.cardmanager.util.BackupJson
import com.example.cardmanager.util.ImageArchive
import com.example.cardmanager.util.Formatters
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding

    private val app: CardManagerApp get() = application as CardManagerApp
    private val prefs get() = app.prefs
    private val repository get() = app.repository

    private val fragments = mutableMapOf<Int, Fragment>()
    private var currentTab = R.id.nav_deliver
    private var backupImagePins = emptyList<String>()
    private fun releaseBackupImages() {
        app.imageStore.unpin(backupImagePins)
        backupImagePins = emptyList()
    }

    private val exportLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
            if (uri != null) exportBackup(uri)
        }

    private val importLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) readBackup(uri)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        if (resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE) {
            // Short landscape windows use icon-only navigation rather than overlapping icon/label pairs.
            binding.bottomNav.labelVisibilityMode = com.google.android.material.navigation.NavigationBarView.LABEL_VISIBILITY_UNLABELED
            binding.bottomNav.layoutParams = binding.bottomNav.layoutParams.apply {
                height = (56 * resources.displayMetrics.density).toInt()
            }
        }

        WindowCompat.setDecorFitsSystemWindows(window, false)
        ViewCompat.setOnApplyWindowInsetsListener(binding.mainContent) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            // Edge-to-edge does not resize the content for the IME automatically.
            // Reserve its actual bottom inset, then reveal the focused editor after layout.
            val imeBottom = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            view.setPadding(bars.left, bars.top, bars.right, maxOf(bars.bottom, imeBottom))
            if (insets.isVisible(WindowInsetsCompat.Type.ime())) {
                view.doOnLayout {
                    val input = view.findFocus() as? android.widget.EditText
                    if (input?.isShown == true) input.post {
                        if (input.hasFocus()) input.requestRectangleOnScreen(
                            android.graphics.Rect(0, 0, input.width, input.height), true)
                    }
                }
            }
            insets
        }
        WindowInsetsControllerCompat(window, binding.root).apply {
            isAppearanceLightStatusBars = resources.getBoolean(R.bool.light_system_bars)
            isAppearanceLightNavigationBars = resources.getBoolean(R.bool.light_system_bars)
        }

        binding.bottomNav.setOnItemSelectedListener { item ->
            showTab(item.itemId)
            true
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (supportFragmentManager.backStackEntryCount > 0) {
                    supportFragmentManager.popBackStack()
                    return
                }
                if (currentTab == R.id.nav_template &&
                    (fragments[R.id.nav_template] as? TemplateFragment)?.handleBack() == true) return
                if (currentTab != R.id.nav_deliver) {
                    selectTab(R.id.nav_deliver)
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })

        if (savedInstanceState == null) {
            // 底部导航默认选中第一项，这里只需要挂载一次 Fragment
            showTab(R.id.nav_deliver)
        } else {
            currentTab = savedInstanceState.getInt(KEY_TAB, R.id.nav_deliver)
            restoreFragmentMap()
            if (binding.bottomNav.selectedItemId == currentTab) {
                showTab(currentTab)
            } else {
                binding.bottomNav.selectedItemId = currentTab
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt(KEY_TAB, currentTab)
        super.onSaveInstanceState(outState)
    }

    private fun restoreFragmentMap() {
        TAB_IDS.forEach { id ->
            supportFragmentManager.findFragmentByTag(tagFor(id))?.let { fragments[id] = it }
        }
    }

    private fun showTab(id: Int) {
        currentTab = id
        if (supportFragmentManager.backStackEntryCount > 0) {
            supportFragmentManager.popBackStack()
        }
        val target = fragments.getOrPut(id) { createFragment(id) }
        val transaction = supportFragmentManager.beginTransaction()
        fragments.forEach { (fragmentId, fragment) ->
            if (fragmentId != id && fragment.isAdded && !fragment.isHidden) {
                transaction.hide(fragment)
                transaction.setMaxLifecycle(fragment, androidx.lifecycle.Lifecycle.State.CREATED)
            }
        }
        when {
            !target.isAdded -> {
                transaction.add(R.id.container, target, tagFor(id))
                transaction.setMaxLifecycle(target, androidx.lifecycle.Lifecycle.State.RESUMED)
            }
            target.isHidden -> {
                transaction.show(target)
                transaction.setMaxLifecycle(target, androidx.lifecycle.Lifecycle.State.RESUMED)
            }
            else -> {
                transaction.setMaxLifecycle(target, androidx.lifecycle.Lifecycle.State.RESUMED)
            }
        }
        transaction.commit()
    }

    private fun createFragment(id: Int): Fragment = when (id) {
        R.id.nav_inventory -> InventoryFragment()
        R.id.nav_quick -> QuickCopyFragment()
        R.id.nav_template -> TemplateFragment()
        R.id.nav_me -> MeFragment()
        else -> DeliverFragment()
    }

    private fun tagFor(id: Int): String = when (id) {
        R.id.nav_inventory -> TAG_INVENTORY
        R.id.nav_quick -> TAG_QUICK
        R.id.nav_template -> TAG_TEMPLATE
        R.id.nav_me -> TAG_ME
        else -> TAG_DELIVER
    }

    // ---------- 跨页跳转 ----------

    fun openInventory(type: String) {
        prefs.selectedType = type
        (fragments[R.id.nav_inventory] as? InventoryFragment)?.selectType(type)
        selectTab(R.id.nav_inventory)
    }

    fun openDelivery(type: String, cardId: Long) {
        prefs.selectedType = type
        val fragment = fragments.getOrPut(R.id.nav_deliver) { DeliverFragment() } as DeliverFragment
        fragment.selectCard(type, cardId)
        selectTab(R.id.nav_deliver)
    }

    fun openTemplate(type: String) {
        prefs.selectedType = type
        selectTab(R.id.nav_template)
        (fragments[R.id.nav_template] as? TemplateFragment)?.switchType(type)
    }

    private fun selectTab(id: Int) {
        if (binding.bottomNav.selectedItemId == id) {
            showTab(id)
        } else {
            binding.bottomNav.selectedItemId = id
        }
    }

    // ---------- 反馈 ----------

    fun showMessage(message: String) {
        Snackbar.make(binding.root, message, Snackbar.LENGTH_SHORT)
            .setAnchorView(binding.bottomNav)
            .show()
    }

    // ---------- 外观 ----------

    fun showAppearanceDialog() {
        val prefs = (application as CardManagerApp).prefs
        val labels = arrayOf(
            getString(R.string.appearance_system),
            getString(R.string.appearance_light),
            getString(R.string.appearance_dark)
        )
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.appearance_title)
            .setSingleChoiceItems(labels, prefs.appearance) { dialog, which ->
                prefs.appearance = which
                (application as CardManagerApp).applyAppearance()
                dialog.dismiss()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    // ---------- 发货记录（二级页） ----------

    fun showHistory(initialDate: com.example.cardmanager.ui.HistoryDateFilter? = null) {
        val existing = supportFragmentManager.findFragmentByTag(TAG_HISTORY_PAGE) as? HistoryFragment
        if (existing != null) {
            if (initialDate != null) existing.applyInitialDateFilter(initialDate)
            return
        }
        val fragment = HistoryFragment.newInstance(initialDate)
        supportFragmentManager.beginTransaction()
            .setCustomAnimations(
                android.R.anim.fade_in, android.R.anim.fade_out,
                android.R.anim.fade_in, android.R.anim.fade_out
            )
            .add(R.id.container, fragment, TAG_HISTORY_PAGE)
            .addToBackStack(TAG_HISTORY_PAGE)
            .commit()
    }

    // ---------- 备份 ----------

    fun showBackupDialog() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.backup_title)
            .setItems(
                arrayOf(getString(R.string.backup_export), getString(R.string.backup_restore))
            ) { _, which ->
                if (which == 0) {
                    exportLauncher.launch("cardmanager-backup-${Formatters.fileStamp()}.zip")
                } else {
                    importLauncher.launch(arrayOf("application/zip", "application/json", "text/plain", "application/octet-stream", "application/x-zip-compressed"))
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun exportBackup(uri: Uri) {
        lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val stream = contentResolver.openOutputStream(uri)
                        ?: throw IllegalStateException("无法写入文件")
                    stream.use { output ->
                        repository.withMediaLock {
                            ImageArchive.write(repository.exportBackup(), app.imageStore, output)
                        }
                    }
                }
                showMessage(getString(R.string.backup_exported))
            } catch (e: Exception) {
                showMessage(getString(R.string.backup_export_failed, e.message ?: "未知错误"))
            }
        }
    }

    private fun readBackup(uri: Uri) {
        lifecycleScope.launch {
            val data = try {
                val imported = withContext(Dispatchers.IO) {
                    val stream = contentResolver.openInputStream(uri)
                        ?: throw IllegalStateException("无法读取文件")
                    stream.use { ImageArchive.read(it, app.imageStore) }
                }
                releaseBackupImages()
                backupImagePins = imported.pinned
                imported.data
            } catch (e: Exception) {
                showMessage(getString(R.string.backup_file_invalid, e.message ?: "未知错误"))
                return@launch
            }

            if (data.cardCodes.isEmpty() && data.deliveryRecords.isEmpty() && data.templates.isEmpty() && data.quickSnippets.isEmpty()) {
                releaseBackupImages()
                showMessage(getString(R.string.backup_empty))
                return@launch
            }
            confirmRestore(data)
        }
    }

    private fun confirmRestore(data: BackupData) {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.backup_mode_title)
            .setMessage(
                getString(
                    R.string.backup_mode_message,
                    data.cardCodes.size,
                    data.deliveryRecords.size,
                    data.quickSnippets.size
                )
            )
            .setPositiveButton(R.string.backup_mode_merge) { _, _ -> performRestore(data, replace = false) }
            .setNegativeButton(R.string.backup_mode_replace) { _, _ -> confirmReplace(data) }
            .setNeutralButton(R.string.cancel) { _, _ -> releaseBackupImages() }
            .setOnCancelListener { releaseBackupImages() }
            .show()
    }

    private fun confirmReplace(data: BackupData) {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.backup_replace_confirm_title)
            .setMessage(R.string.backup_replace_confirm_message)
            .setPositiveButton(R.string.confirm) { _, _ -> performRestore(data, replace = true) }
            .setNegativeButton(R.string.cancel) { _, _ -> releaseBackupImages() }
            .setOnCancelListener { releaseBackupImages() }
            .show()
    }

    private fun performRestore(data: BackupData, replace: Boolean) {
        lifecycleScope.launch {
            try {
                val outcome = withContext(Dispatchers.IO) {
                    repository.restoreBackup(data, replaceExisting = replace)
                }
                Toast.makeText(
                    this@MainActivity,
                    getString(
                        R.string.backup_restored,
                        outcome.codesAdded,
                        outcome.recordsAdded,
                        outcome.templatesAdded,
                        outcome.snippetsAdded
                    ),
                    Toast.LENGTH_LONG
                ).show()
                // 恢复后重建界面，避免残留旧的「本次文案」状态
                recreate()
            } catch (e: Exception) {
                showMessage(getString(R.string.backup_restore_failed, e.message ?: "未知错误"))
            } finally {
                releaseBackupImages()
            }
        }
    }

    override fun onDestroy() {
        releaseBackupImages()
        super.onDestroy()
    }

    /** 类型管理：新增 / 改名 / 删除。 */
    fun showTypeManagerDialog() {
        val dialogBinding = DialogTypeManagerBinding.inflate(layoutInflater)

        val adapter = TypeManagerAdapter(
            onRename = { entity -> showRenameTypeDialog(entity) },
            onDelete = { entity -> showTypeActions(entity) }
        )
        dialogBinding.typeList.layoutManager = androidx.recyclerview.widget.LinearLayoutManager(this)
        dialogBinding.typeList.adapter = adapter

        dialogBinding.btnAddType.setOnClickListener {
            val name = dialogBinding.inputNewType.text.toString().trim()
            if (name.isEmpty()) {
                showMessage(getString(R.string.type_manager_empty_name))
                return@setOnClickListener
            }
            lifecycleScope.launch {
                repository.addType(name)
                prefs.notifyTypesChanged()
                dialogBinding.inputNewType.text?.clear()
                showMessage(getString(R.string.type_manager_added))
            }
        }

        // 先取到首屏数据再 show()：窗口创建时内容就是齐的，
        // 不会出现"空壳先弹出、再被数据撑大"的先小后大，也不用灰屏等待
        lifecycleScope.launch {
            val initial = repository.observeAllTypes().first()
            if (isDestroyed || isFinishing) return@launch
            val dialog = MaterialAlertDialogBuilder(this@MainActivity)
                .setTitle(R.string.type_names)
                .setView(dialogBinding.root, 0, 0, 0, 0)
                .setPositiveButton(R.string.confirm, null)
                .show()
            val decor = dialog.window?.decorView
            decor?.alpha = 0f
            val collectJob = launch {
                repository.observeAllTypes().collect { adapter.submitList(it) }
            }
            dialog.setOnDismissListener { collectJob.cancel() }
            // 数据已在适配器里，等一帧布局完成即可淡入
            dialogBinding.typeList.post {
                decor?.animate()?.alpha(1f)?.setDuration(120)?.start()
            }
        }
    }

    private fun showRenameTypeDialog(entity: CardTypeEntity) {
        val editor = DialogRenameTypeBinding.inflate(layoutInflater)
        val input = editor.inputName.apply {
            setText(entity.name)
            setSelection(entity.name.length)
        }
        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.type_manager_rename_title)
            .setView(editor.root)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.save, null)
            .create()
        dialog.setOnShowListener {
            val save = dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE)
            save.setOnClickListener {
                val newName = input.text.toString().trim()
                if (newName.isEmpty()) {
                    editor.nameLayout.error = getString(R.string.type_manager_empty_name)
                    return@setOnClickListener
                }
                if (newName == entity.name) {
                    dialog.dismiss()
                    return@setOnClickListener
                }
                save.isEnabled = false
                lifecycleScope.launch {
                    try {
                        repository.renameType(entity.key, newName)
                        prefs.notifyTypesChanged()
                        dialog.dismiss()
                        showMessage(getString(R.string.type_manager_renamed))
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        editor.nameLayout.error = getString(R.string.type_manager_rename_failed)
                        save.isEnabled = true
                    }
                }
            }
            input.setOnEditorActionListener { _, actionId, _ ->
                if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_DONE) {
                    save.performClick()
                    true
                } else false
            }
            input.requestFocus()
        }
        dialog.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
        dialog.show()
    }

    private fun showTypeActions(entity: CardTypeEntity) {
        val action = if (entity.isArchived) "恢复使用" else "停用类型"
        MaterialAlertDialogBuilder(this).setTitle(entity.name)
            .setItems(arrayOf(action, "删除空类型")) { _, index ->
                if (index == 1) confirmDeleteType(entity)
                else MaterialAlertDialogBuilder(this).setTitle("$action？")
                    .setMessage(if (entity.isArchived) "恢复后重新出现在出库类型中，原模板与记录保持不变。" else "保留类型、模板与历史记录。仍有待取出卡密或待确认任务时不能停用，请先处理；停用后可在这里恢复。")
                    .setNegativeButton("取消", null).setPositiveButton(action) { _, _ ->
                        lifecycleScope.launch {
                            try {
                                val ok = if (entity.isArchived) repository.unarchiveType(entity.key) else repository.archiveType(entity.key)
                                if (ok) { prefs.notifyTypesChanged(); showMessage("已${if (entity.isArchived) "恢复" else "停用"}") }
                                else showMessage("操作未完成：请处理待取出库存、待确认任务，并至少保留一个启用类型")
                            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                            catch (e: Exception) { showMessage(e.message ?: "操作失败，请重试") }
                        }
                    }.show()
            }.setNegativeButton("取消", null).show()
    }

    private fun confirmDeleteType(entity: CardTypeEntity) {
        lifecycleScope.launch {
            val unused = withContext(Dispatchers.IO) {
                // 统计该类型卡密和历史数量，提示用户
                val db = AppDatabase.get(this@MainActivity)
                val codes = db.cardCodeDao().count(entity.key, "UNUSED") +
                    db.cardCodeDao().count(entity.key, "GENERATED") +
                    db.cardCodeDao().count(entity.key, "SHIPPED")
                codes
            }
            val records = withContext(Dispatchers.IO) {
                // 通过备份导出接口太贵，直接用 DAO 查
                AppDatabase.get(this@MainActivity).deliveryRecordDao().countByType(entity.key)
            }
            MaterialAlertDialogBuilder(this@MainActivity)
                .setTitle(R.string.type_manager_delete_title)
                .setMessage(getString(
                    R.string.type_manager_delete_message, entity.name, unused, records))
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.delete) { _, _ ->
                    lifecycleScope.launch {
                        val ok = repository.deleteType(entity.key)
                        if (ok) {
                            prefs.notifyTypesChanged()
                            showMessage(getString(R.string.type_manager_deleted))
                        } else {
                            showMessage("不能删除：类型仍有库存或历史记录，或是最后一个启用类型。请使用停用保留数据。")
                        }
                    }
                }
                .show()
        }
    }

    fun showTypeNamesDialog() = showTypeManagerDialog()

    fun showAbout() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.about_title)
            .setMessage(getString(R.string.about_message, BuildConfig.VERSION_NAME))
            .setPositiveButton(R.string.confirm, null)
            .show()
    }

    private companion object {
        const val KEY_TAB = "selected_tab"
        const val TAG_DELIVER = "tab_deliver"
        const val TAG_INVENTORY = "tab_inventory"
        const val TAG_QUICK = "tab_quick"
        const val TAG_HISTORY = "tab_history"
        const val TAG_TEMPLATE = "tab_template"
        const val TAG_ME = "tab_me"
        const val TAG_HISTORY_PAGE = "history_page"

        val TAB_IDS = listOf(
            R.id.nav_deliver,
            R.id.nav_inventory,
            R.id.nav_quick,
            R.id.nav_template,
            R.id.nav_me
        )
    }
}
