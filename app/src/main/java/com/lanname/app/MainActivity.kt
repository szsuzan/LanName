package com.lanname.app

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch

class MainActivity : AppCompatActivity() {
    private lateinit var statusDot: View
    private lateinit var statusTitle: TextView
    private lateinit var statusSubtitle: TextView
    private lateinit var hostnameView: TextView
    private lateinit var addressView: TextView
    private lateinit var hostRecordView: TextView
    private lateinit var serviceRecordView: TextView
    private lateinit var verifyCommandView: TextView
    private lateinit var toggle: MaterialSwitch
    private lateinit var allowNotifications: MaterialButton

    private var latestStatus = MdnsRuntime.status
    private val statusListener: (MdnsRuntime.Status) -> Unit = { status ->
        latestStatus = status
        render(status)
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        updateNotificationPermissionUi()
        if (!granted) {
            Toast.makeText(this, R.string.notifications_denied, Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        applyEdgeToEdge(findViewById(R.id.root))

        statusDot = findViewById(R.id.status_dot)
        statusTitle = findViewById(R.id.status_title)
        statusSubtitle = findViewById(R.id.status_subtitle)
        hostnameView = findViewById(R.id.hostname)
        addressView = findViewById(R.id.address)
        hostRecordView = findViewById(R.id.host_record)
        serviceRecordView = findViewById(R.id.service_record)
        verifyCommandView = findViewById(R.id.verify_command)
        toggle = findViewById(R.id.toggle)
        allowNotifications = findViewById(R.id.allow_notifications)

        findViewById<MaterialToolbar>(R.id.toolbar).setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.action_qr -> {
                    showQrCode()
                    true
                }
                R.id.action_diagnostics -> {
                    startActivity(Intent(this, DiagnosticsActivity::class.java))
                    true
                }
                R.id.action_settings -> {
                    openSettings()
                    true
                }
                else -> false
            }
        }
        findViewById<MaterialButton>(R.id.copy).setOnClickListener { copyHostname() }
        findViewById<MaterialButton>(R.id.share).setOnClickListener { shareHostname() }
        allowNotifications.setOnClickListener {
            if (Build.VERSION.SDK_INT >= 33) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        toggle.setOnCheckedChangeListener { _, checked ->
            if (checked == HostnameStore.isEnabled(this)) return@setOnCheckedChangeListener
            HostnameStore.setEnabled(this, checked)
            if (checked) {
                if (!MdnsService.start(this)) {
                    Toast.makeText(this, R.string.start_failed, Toast.LENGTH_LONG).show()
                }
            } else {
                MdnsService.stop(this)
            }
            render(latestStatus)
        }

        if (HostnameStore.isEnabled(this)) MdnsService.start(this)
        maybeAskForNotifications()
        updateNotificationPermissionUi()
        if (HostnameStore.isEnabled(this) && MdnsRuntime.status.phase == MdnsRuntime.Phase.ERROR) {
            Toast.makeText(this, R.string.start_failed, Toast.LENGTH_LONG).show()
        }
    }

    override fun onStart() {
        super.onStart()
        MdnsRuntime.addListener(statusListener)
    }

    override fun onStop() {
        MdnsRuntime.removeListener(statusListener)
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        updateNotificationPermissionUi()
        render(latestStatus)
    }

    private fun render(status: MdnsRuntime.Status) {
        val enabled = HostnameStore.isEnabled(this)
        if (toggle.isChecked != enabled) toggle.isChecked = enabled

        val phase = when {
            !enabled -> MdnsRuntime.Phase.STOPPED
            status.phase == MdnsRuntime.Phase.STOPPED -> MdnsRuntime.Phase.STARTING
            else -> status.phase
        }
        val conflict = phase == MdnsRuntime.Phase.ADVERTISING && status.conflict

        val titleRes: Int
        val subtitleRes: Int
        val dotColorRes: Int
        when (phase) {
            MdnsRuntime.Phase.ADVERTISING -> {
                titleRes = R.string.status_live_title
                subtitleRes = if (conflict) R.string.status_conflict_subtitle else R.string.status_live_subtitle
                dotColorRes = if (conflict) R.color.status_waiting else R.color.status_live
            }
            MdnsRuntime.Phase.STARTING -> {
                titleRes = R.string.status_starting_title
                subtitleRes = R.string.status_starting_subtitle
                dotColorRes = R.color.status_waiting
            }
            MdnsRuntime.Phase.WAITING -> {
                titleRes = R.string.status_waiting_title
                subtitleRes = R.string.status_waiting_subtitle
                dotColorRes = R.color.status_waiting
            }
            MdnsRuntime.Phase.ERROR -> {
                titleRes = R.string.status_error_title
                subtitleRes = R.string.status_error_subtitle
                dotColorRes = R.color.status_error
            }
            MdnsRuntime.Phase.STOPPED -> {
                titleRes = R.string.status_stopped_title
                subtitleRes = R.string.status_stopped_subtitle
                dotColorRes = R.color.on_surface_variant
            }
        }

        val label = when {
            phase == MdnsRuntime.Phase.ADVERTISING ->
                status.actualName.ifEmpty { status.hostname.ifEmpty { HostnameStore.get(this) } }
            else -> status.hostname.ifEmpty { HostnameStore.get(this) }
        }
        val display = getString(R.string.hostname_display, label)
        val ip = status.ipv4 ?: status.ipv6
        val primaryService = status.services.firstOrNull()?.type ?: getString(R.string.service_none)

        statusTitle.setText(titleRes)
        statusSubtitle.setText(subtitleRes)
        statusDot.backgroundTintList =
            ColorStateList.valueOf(ContextCompat.getColor(this, dotColorRes))
        hostnameView.text = display
        verifyCommandView.text = getString(R.string.record_verify_value, display)

        if (phase == MdnsRuntime.Phase.ADVERTISING && ip != null) {
            addressView.text = getString(R.string.address_service, ip, primaryService)
            hostRecordView.text = getString(R.string.record_host_value, display, ip)
            serviceRecordView.text = if (status.services.isEmpty()) {
                getString(R.string.service_none)
            } else {
                status.services.joinToString(" · ") { "${it.type}:${it.port}" }
            }
        } else {
            addressView.setText(
                when (phase) {
                    MdnsRuntime.Phase.STARTING -> R.string.address_starting
                    MdnsRuntime.Phase.WAITING -> R.string.address_waiting
                    MdnsRuntime.Phase.ERROR -> R.string.address_error
                    else -> R.string.address_stopped
                }
            )
            hostRecordView.text = if (phase == MdnsRuntime.Phase.STARTING || phase == MdnsRuntime.Phase.WAITING) {
                getString(R.string.record_host_pending, display)
            } else {
                getString(R.string.record_host_not_published, display)
            }
            serviceRecordView.setText(R.string.service_not_published)
        }
    }

    private fun currentDisplayName(): String {
        val status = MdnsRuntime.status
        val label = status.actualName.ifEmpty {
            status.hostname.ifEmpty { HostnameStore.get(this) }
        }
        return getString(R.string.hostname_display, label)
    }

    private fun copyHostname() {
        val display = currentDisplayName()
        val clipboard = getSystemService(ClipboardManager::class.java)
        clipboard.setPrimaryClip(
            ClipData.newPlainText(getString(R.string.hostname_label), display)
        )
        Toast.makeText(this, getString(R.string.copied, display), Toast.LENGTH_SHORT).show()
    }

    private fun shareHostname() {
        val share = Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, getString(R.string.share_text, currentDisplayName()))
        startActivity(Intent.createChooser(share, getString(R.string.share_chooser)))
    }

    private fun showQrCode() {
        val display = currentDisplayName()
        val density = resources.displayMetrics.density
        val image = ImageView(this).apply {
            setImageBitmap(QrCode.bitmap(display, 640))
            contentDescription = getString(R.string.qr_description, display)
            adjustViewBounds = true
        }
        val container = FrameLayout(this).apply {
            setPadding((24 * density).toInt(), (16 * density).toInt(), (24 * density).toInt(), 0)
            addView(
                image,
                FrameLayout.LayoutParams(
                    (240 * density).toInt(),
                    (240 * density).toInt(),
                    Gravity.CENTER_HORIZONTAL
                )
            )
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(display)
            .setView(container)
            .setPositiveButton(R.string.close, null)
            .show()
    }

    private fun openSettings() {
        startActivity(Intent(this, SettingsActivity::class.java))
    }

    private fun maybeAskForNotifications() {
        if (Build.VERSION.SDK_INT < 33 || !HostnameStore.isEnabled(this)) return
        if (!needsNotificationPermission() || HostnameStore.notificationsAsked(this)) return
        HostnameStore.setNotificationsAsked(this, true)
        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun needsNotificationPermission(): Boolean =
        Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED

    private fun updateNotificationPermissionUi() {
        allowNotifications.visibility = if (needsNotificationPermission()) View.VISIBLE else View.GONE
    }
}
