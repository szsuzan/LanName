package com.lanname.app

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

/** Non-exported trampoline used only by the notification Copy action. */
class CopyHostnameActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val status = MdnsRuntime.status
        val label = status.actualName.ifEmpty {
            status.hostname.ifEmpty { HostnameStore.get(this) }
        }
        val display = getString(R.string.hostname_display, label)
        getSystemService(ClipboardManager::class.java)
            .setPrimaryClip(ClipData.newPlainText(getString(R.string.hostname_label), display))
        Toast.makeText(this, getString(R.string.copied, display), Toast.LENGTH_SHORT).show()
        finish()
    }
}
