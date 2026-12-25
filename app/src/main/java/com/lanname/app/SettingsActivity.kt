package com.lanname.app

import android.os.Bundle
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.widget.doAfterTextChanged
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout

class SettingsActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        applyEdgeToEdge(findViewById(R.id.root))

        findViewById<MaterialToolbar>(R.id.toolbar).setNavigationOnClickListener { finish() }

        val input = findViewById<TextInputEditText>(R.id.hostname_input)
        val intro = findViewById<TextView>(R.id.settings_intro)
        val preview = findViewById<TextView>(R.id.preview)
        val recentLabel = findViewById<TextView>(R.id.recent_label)
        val recentGroup = findViewById<ChipGroup>(R.id.recent_group)

        val httpSwitch = findViewById<MaterialSwitch>(R.id.http_switch)
        val httpPortLayout = findViewById<TextInputLayout>(R.id.http_port_layout)
        val httpPortInput = findViewById<TextInputEditText>(R.id.http_port)
        val sshSwitch = findViewById<MaterialSwitch>(R.id.ssh_switch)
        val sftpSwitch = findViewById<MaterialSwitch>(R.id.sftp_switch)
        val sshPortLayout = findViewById<TextInputLayout>(R.id.ssh_port_layout)
        val sshPortInput = findViewById<TextInputEditText>(R.id.ssh_port)
        val txtInput = findViewById<TextInputEditText>(R.id.txt_input)
        val lanSwitch = findViewById<MaterialSwitch>(R.id.lan_switch)
        val ipv6Switch = findViewById<MaterialSwitch>(R.id.ipv6_switch)
        val wakeSwitch = findViewById<MaterialSwitch>(R.id.wake_switch)
        val bootSwitch = findViewById<MaterialSwitch>(R.id.boot_switch)

        fun updatePreview() {
            val display = getString(
                R.string.hostname_display,
                HostnameStore.normalize(input.text?.toString().orEmpty())
            )
            preview.text = display
            intro.text = getString(R.string.settings_intro, display)
        }

        input.setText(HostnameStore.get(this))
        input.doAfterTextChanged { updatePreview() }
        updatePreview()

        httpSwitch.isChecked = HostnameStore.isHttpEnabled(this)
        httpPortInput.setText(getString(R.string.port_value, HostnameStore.httpPort(this)))
        sshSwitch.isChecked = HostnameStore.isSshEnabled(this)
        sftpSwitch.isChecked = HostnameStore.isSftpEnabled(this)
        sshPortInput.setText(getString(R.string.port_value, HostnameStore.sshPort(this)))
        txtInput.setText(HostnameStore.txt(this))
        lanSwitch.isChecked = HostnameStore.isLanOnly(this)
        ipv6Switch.isChecked = HostnameStore.isIpv6Enabled(this)
        wakeSwitch.isChecked = HostnameStore.isKeepAwake(this)
        bootSwitch.isChecked = HostnameStore.isBootEnabled(this)

        httpPortLayout.isEnabled = httpSwitch.isChecked
        sshPortLayout.isEnabled = sshSwitch.isChecked || sftpSwitch.isChecked
        httpSwitch.setOnCheckedChangeListener { _, checked -> httpPortLayout.isEnabled = checked }
        sshSwitch.setOnCheckedChangeListener { _, _ ->
            sshPortLayout.isEnabled = sshSwitch.isChecked || sftpSwitch.isChecked
        }
        sftpSwitch.setOnCheckedChangeListener { _, _ ->
            sshPortLayout.isEnabled = sshSwitch.isChecked || sftpSwitch.isChecked
        }

        val history = HostnameStore.history(this)
        if (history.isEmpty()) {
            recentLabel.visibility = TextView.GONE
            recentGroup.visibility = TextView.GONE
        } else {
            history.forEach { name ->
                val chip = Chip(this).apply {
                    text = getString(R.string.hostname_display, name)
                    isCheckable = false
                    setOnClickListener {
                        input.setText(name)
                        input.setSelection(input.text?.length ?: 0)
                    }
                }
                recentGroup.addView(chip)
            }
        }

        input.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                save(
                    input, httpSwitch, httpPortLayout, httpPortInput,
                    sshSwitch, sftpSwitch, sshPortLayout, sshPortInput, txtInput,
                    lanSwitch, ipv6Switch, wakeSwitch, bootSwitch
                )
                true
            } else {
                false
            }
        }
        findViewById<MaterialButton>(R.id.save).setOnClickListener {
            save(
                input, httpSwitch, httpPortLayout, httpPortInput,
                sshSwitch, sftpSwitch, sshPortLayout, sshPortInput, txtInput,
                lanSwitch, ipv6Switch, wakeSwitch, bootSwitch
            )
        }
        findViewById<MaterialButton>(R.id.reset).setOnClickListener {
            input.setText(HostnameStore.default(this))
            input.setSelection(input.text?.length ?: 0)
        }
    }

    private fun save(
        input: EditText,
        httpSwitch: MaterialSwitch,
        httpPortLayout: TextInputLayout,
        httpPortInput: EditText,
        sshSwitch: MaterialSwitch,
        sftpSwitch: MaterialSwitch,
        sshPortLayout: TextInputLayout,
        sshPortInput: EditText,
        txtInput: EditText,
        lanSwitch: MaterialSwitch,
        ipv6Switch: MaterialSwitch,
        wakeSwitch: MaterialSwitch,
        bootSwitch: MaterialSwitch,
    ): Boolean {
        httpPortLayout.error = null
        sshPortLayout.error = null

        val httpPort = httpPortInput.text?.toString()?.toIntOrNull()
        if (httpSwitch.isChecked && (httpPort == null || httpPort !in 1..65535)) {
            httpPortLayout.error = getString(R.string.port_error)
            return false
        }
        val sshPort = sshPortInput.text?.toString()?.toIntOrNull()
        if ((sshSwitch.isChecked || sftpSwitch.isChecked) && (sshPort == null || sshPort !in 1..65535)) {
            sshPortLayout.error = getString(R.string.port_error)
            return false
        }

        val hostname = HostnameStore.set(this, input.text?.toString().orEmpty())
        HostnameStore.setServices(
            context = this,
            httpEnabled = httpSwitch.isChecked,
            httpPort = httpPort ?: 80,
            sshEnabled = sshSwitch.isChecked,
            sftpEnabled = sftpSwitch.isChecked,
            sshPort = sshPort ?: 22,
            txt = txtInput.text?.toString().orEmpty(),
        )
        HostnameStore.setLanOnly(this, lanSwitch.isChecked)
        HostnameStore.setIpv6Enabled(this, ipv6Switch.isChecked)
        HostnameStore.setKeepAwake(this, wakeSwitch.isChecked)
        HostnameStore.setBootEnabled(this, bootSwitch.isChecked)
        HostnameStore.setEnabled(this, true)
        MdnsRuntime.log("Settings saved: ${getString(R.string.hostname_display, hostname)}")
        if (!MdnsService.start(this)) {
            Toast.makeText(this, R.string.start_failed, Toast.LENGTH_LONG).show()
        }
        finish()
        return true
    }
}
