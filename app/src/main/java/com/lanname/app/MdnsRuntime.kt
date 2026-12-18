package com.lanname.app

import android.os.Handler
import android.os.Looper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CopyOnWriteArraySet

/** In-process status and recent events shared by the service and UI. */
object MdnsRuntime {
    enum class Phase { STOPPED, STARTING, ADVERTISING, WAITING, ERROR }

    data class ServiceSummary(val type: String, val name: String, val port: Int)

    data class Status(
        val phase: Phase = Phase.STOPPED,
        val hostname: String = "",
        val actualName: String = "",
        val conflict: Boolean = false,
        val interfaceName: String? = null,
        val ipv4: String? = null,
        val ipv6: String? = null,
        val services: List<ServiceSummary> = emptyList(),
        val message: String? = null,
    )

    private const val MAX_LOGS = 60
    private val mainHandler = Handler(Looper.getMainLooper())
    private val listeners = CopyOnWriteArraySet<(Status) -> Unit>()
    private val logLines = ArrayDeque<String>()
    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.US)

    @Volatile
    var status: Status = Status()
        private set

    fun update(newStatus: Status) {
        status = newStatus
        notifyListeners()
    }

    fun log(message: String) {
        val line = synchronized(logLines) {
            val stamped = "${timeFormat.format(Date())}  $message"
            logLines.addLast(stamped)
            while (logLines.size > MAX_LOGS) logLines.removeFirst()
            stamped
        }
        android.util.Log.i("MdnsService", line)
        notifyListeners()
    }

    fun logs(): List<String> = synchronized(logLines) { logLines.toList() }

    fun addListener(listener: (Status) -> Unit) {
        listeners.add(listener)
        listener(status)
    }

    fun removeListener(listener: (Status) -> Unit) {
        listeners.remove(listener)
    }

    private fun notifyListeners() {
        mainHandler.post { listeners.forEach { it(status) } }
    }
}
