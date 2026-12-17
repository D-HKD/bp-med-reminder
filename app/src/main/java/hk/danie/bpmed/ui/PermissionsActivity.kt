package hk.danie.bpmed.ui

import android.Manifest
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import hk.danie.bpmed.R
import hk.danie.bpmed.databinding.ActivityPermissionsBinding
import hk.danie.bpmed.databinding.ItemPermissionBinding
import hk.danie.bpmed.notify.Notifier
import hk.danie.bpmed.reminder.ReminderEngine
import hk.danie.bpmed.util.PermissionUtils

class PermissionsActivity : AppCompatActivity() {

    companion object {
        private const val UI_PREFS = "bp_ui_prefs"
        private const val KEY_NOTIFICATION_REQUESTED = "notification_requested"
    }

    private lateinit var binding: ActivityPermissionsBinding
    private var lastCriticalOk = false

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {
            render()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPermissionsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        lastCriticalOk = criticalPermissionsOk()

        binding.btnBack.setOnClickListener { finish() }
        binding.btnTest.setOnClickListener {
            if (Notifier.testNotification(this)) {
                Toast.makeText(this, R.string.test_notification_sent, Toast.LENGTH_LONG).show()
            } else {
                Toast.makeText(this, R.string.test_notification_blocked, Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val criticalOk = criticalPermissionsOk()
        if (!lastCriticalOk && criticalOk) {
            ReminderEngine.rebuildAll(this)
        }
        lastCriticalOk = criticalOk
        render()
    }

    private fun criticalPermissionsOk(): Boolean =
        PermissionUtils.notificationsOkay(this) && PermissionUtils.canScheduleExactAlarms(this)

    private fun render() {
        binding.permissionsContainer.removeAllViews()

        addRow(
            title = "通知",
            description = "提醒會用通知同提示聲顯示。冇咗通知權限，就收唔到食藥提醒。",
            ok = PermissionUtils.notificationsOkay(this),
            okText = "已開啟",
            badText = "未開啟",
            actionLabel = "開啟通知",
            onAction = { requestOrOpenNotifications() }
        )

        addRow(
            title = "準時鬧鐘",
            description = "確保到鐘準時彈出，就算手機閒置都唔會遲。",
            ok = PermissionUtils.canScheduleExactAlarms(this),
            okText = "已開啟",
            badText = "未開啟",
            actionLabel = "允許準時提醒",
            onAction = { PermissionUtils.openExactAlarmSettings(this) }
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            addRow(
                title = "鎖屏全螢幕提醒",
                description = "鬧鐘响嗰陣會喺鎖屏直接彈出大字畫面，方便即刻睇到同確認。",
                ok = PermissionUtils.canUseFullScreenIntent(this),
                okText = "已開啟",
                badText = "未開啟",
                actionLabel = "允許全螢幕提醒",
                onAction = { PermissionUtils.openFullScreenIntentSettings(this) }
            )
        } else {
            addRow(
                title = "鎖屏全螢幕提醒",
                description = "呢個 Android 版本通常會自動彈出全螢幕提醒；如果鎖屏見唔到，可以直接撳通知。",
                ok = true,
                okText = "系統支援",
                badText = "—",
                actionLabel = null,
                onAction = null
            )
        }

        addRow(
            title = "電池最佳化",
            description = "將 app 設為唔受電池限制，可以減少被系統暫停提醒嘅機會。",
            ok = PermissionUtils.batteryUnrestricted(this),
            okText = "已關閉限制",
            badText = "仍然限制",
            actionLabel = "關閉電池限制",
            onAction = { PermissionUtils.openBatterySettings(this) }
        )
    }

    private fun addRow(
        title: String,
        description: String,
        ok: Boolean,
        okText: String,
        badText: String,
        actionLabel: String?,
        onAction: (() -> Unit)?
    ) {
        val item = ItemPermissionBinding.inflate(layoutInflater, binding.permissionsContainer, false)
        item.tvPermTitle.text = title
        item.tvPermDesc.text = description
        item.tvPermStatus.text = if (ok) "✓ $okText" else badText
        item.tvPermStatus.setTextColor(
            ContextCompat.getColor(this, if (ok) R.color.green_700 else R.color.red_700)
        )
        if (ok || actionLabel == null || onAction == null) {
            item.btnPermAction.isVisible = false
        } else {
            item.btnPermAction.isVisible = true
            item.btnPermAction.text = actionLabel
            item.btnPermAction.setOnClickListener { onAction() }
        }
        binding.permissionsContainer.addView(item.root)
    }

    private fun requestOrOpenNotifications() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !PermissionUtils.hasNotificationRuntimePermission(this)
        ) {
            val prefs = getSharedPreferences(UI_PREFS, Context.MODE_PRIVATE)
            if (!prefs.getBoolean(KEY_NOTIFICATION_REQUESTED, false)) {
                prefs.edit().putBoolean(KEY_NOTIFICATION_REQUESTED, true).apply()
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                return
            }
        }
        PermissionUtils.openNotificationSettings(this)
    }
}
