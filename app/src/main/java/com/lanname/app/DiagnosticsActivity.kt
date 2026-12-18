package com.lanname.app

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Bundle
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.appbar.MaterialToolbar

class DiagnosticsActivity : AppCompatActivity() {
    private lateinit var diagnosticsText: TextView
    private lateinit var logText: TextView

    private val listener: (MdnsRuntime.Status) -> Unit = { render(it) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_diagnostics)
        applyEdgeToEdge(findViewById(R.id.root))

        diagnosticsText = findViewById(R.id.diagnostics_text)
        logText = findViewById(R.id.diagnostics_log)
        val toolbar = findViewById<MaterialToolbar>(R.id.toolbar)
        toolbar.setNavigationOnClickListener { finish() }
        toolbar.setOnMenuItemClickListener { item ->
            if (item.itemId == R.id.action_copy) {
                copyDiagnostics()
                true
            } else {
                false
            }
        }
    }

    override fun onStart() {
        super.onStart()
        MdnsRuntime.addListener(listener)
    }

    override fun onStop() {
        MdnsRuntime.removeListener(listener)
        super.onStop()
    }

    private fun render(status: MdnsRuntime.Status) {
        val requested = HostnameStore.get(this)
        val advertised = status.actualName.ifEmpty {
            if (status.hostname.isNotEmpty()) status.hostname else requested
        }
        val summary = buildString {
            appendLine("State: ${phaseLabel(status.phase)}")
            appendLine("Requested name: ${getString(R.string.hostname_display, requested)}")
            appendLine(
                "Advertised name: ${getString(R.string.hostname_display, advertised)}" +
                    if (status.conflict) " (renamed to avoid a conflict)" else ""
            )
            appendLine("Interface: ${status.interfaceName ?: "none"}")
            appendLine("IPv4: ${status.ipv4 ?: "none"}")
            appendLine("IPv6: ${status.ipv6 ?: "none"}")
            val services = if (status.services.isEmpty()) {
                "none"
            } else {
                status.services.joinToString(", ") { "${it.type}:${it.port} (${it.name})" }
            }
            appendLine("Services: $services")
            status.message?.let { appendLine("Message: $it") }
        }.trimEnd()
        diagnosticsText.text = summary
        logText.text = MdnsRuntime.logs().asReversed().joinToString("\n")
            .ifEmpty { getString(R.string.diagnostics_no_events) }
    }

    private fun phaseLabel(phase: MdnsRuntime.Phase): String = when (phase) {
        MdnsRuntime.Phase.ADVERTISING -> "Advertising"
        MdnsRuntime.Phase.STARTING -> "Starting"
        MdnsRuntime.Phase.WAITING -> "Waiting for network"
        MdnsRuntime.Phase.ERROR -> "Registration failed"
        MdnsRuntime.Phase.STOPPED -> "Stopped"
    }

    private fun copyDiagnostics() {
        val text = diagnosticsText.text.toString() + "\n\nRecent events:\n" + logText.text.toString()
        getSystemService(ClipboardManager::class.java)
            .setPrimaryClip(ClipData.newPlainText(getString(R.string.diagnostics_title), text))
        Toast.makeText(this, R.string.diagnostics_copied, Toast.LENGTH_SHORT).show()
    }
}
