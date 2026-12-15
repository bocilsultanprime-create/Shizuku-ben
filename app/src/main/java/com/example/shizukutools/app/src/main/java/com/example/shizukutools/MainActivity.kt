package com.example.shizukutools

import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.os.Bundle
import android.text.InputType
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import rikka.shizuku.Shizuku
import kotlin.concurrent.thread

class MainActivity : Activity() {

    private lateinit var status: TextView
    private lateinit var output: TextView
    private lateinit var outputScroll: ScrollView

    private val permListener =
        Shizuku.OnRequestPermissionResultListener { _, _ -> runOnUiThread { refreshStatus() } }
    private val binderListener =
        Shizuku.OnBinderReceivedListener { runOnUiThread { refreshStatus() } }
    private val deadListener =
        Shizuku.OnBinderDeadListener { runOnUiThread { refreshStatus() } }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(32), dp(16), dp(16))
        }

        status = TextView(this).apply { textSize = 16f; setTypeface(typeface, Typeface.BOLD) }
        root.addView(status)

        root.addView(button("Beri izin Shizuku") { requestPerm() })
        root.addView(button("Hapus cache semua aplikasi") { runCmd("pm trim-caches 999G") })
        root.addView(button("Hapus data Play Store") { runCmd("pm clear com.android.vending") })
        root.addView(button("Copot update Play Store") {
            runCmd("pm uninstall-system-updates com.android.vending")
        })
        root.addView(button("JALANKAN SEMUA (cache + Play Store)") {
            runCmd(
                "pm trim-caches 999G; " +
                "pm clear com.android.vending; " +
                "pm uninstall-system-updates com.android.vending"
            )
        })

        val input = EditText(this).apply {
            hint = "Command bebas, contoh: pm list packages"
            inputType = InputType.TYPE_CLASS_TEXT
            isSingleLine = true
        }
        root.addView(input)
        root.addView(button("Jalankan command") {
            val c = input.text.toString().trim()
            if (c.isNotEmpty()) runCmd(c)
        })

        output = TextView(this).apply {
            typeface = Typeface.MONOSPACE
            textSize = 12f
            setTextIsSelectable(true)
        }
        outputScroll = ScrollView(this).apply { addView(output) }
        root.addView(
            outputScroll,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        setContentView(root)

        Shizuku.addBinderReceivedListenerSticky(binderListener)
        Shizuku.addBinderDeadListener(deadListener)
        Shizuku.addRequestPermissionResultListener(permListener)
        refreshStatus()
    }

    override fun onDestroy() {
        super.onDestroy()
        Shizuku.removeBinderReceivedListener(binderListener)
        Shizuku.removeBinderDeadListener(deadListener)
        Shizuku.removeRequestPermissionResultListener(permListener)
    }

    private fun button(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        setOnClickListener { onClick() }
    }

    private fun running(): Boolean = try { Shizuku.pingBinder() } catch (e: Throwable) { false }

    private fun granted(): Boolean = try {
        Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    } catch (e: Throwable) { false }

    private fun refreshStatus() {
        status.text = when {
            !running() -> "Status: Shizuku belum jalan (buka app Shizuku & start)"
            !granted() -> "Status: Shizuku jalan, izin belum diberikan"
            else -> "Status: SIAP"
        }
    }

    private fun requestPerm() {
        if (!running()) { log("Shizuku belum jalan. Start dulu di app Shizuku."); return }
        if (granted()) { log("Izin sudah diberikan."); return }
        try { Shizuku.requestPermission(100) } catch (e: Throwable) { log("Gagal minta izin: $e") }
    }

    private fun log(s: String) = runOnUiThread {
        output.append(s + "\n")
        outputScroll.post { outputScroll.fullScroll(ScrollView.FOCUS_DOWN) }
    }

    private fun runCmd(cmd: String) {
        if (!running()) { log("Shizuku belum jalan. Start dulu di app Shizuku."); return }
        if (!granted()) { requestPerm(); return }
        log("$ $cmd")
        thread {
            try {
                val m = Shizuku::class.java.getDeclaredMethod(
                    "newProcess",
                    Array<String>::class.java,
                    Array<String>::class.java,
                    String::class.java
                )
                m.isAccessible = true
                val p = m.invoke(null, arrayOf("sh", "-c", cmd), null, null) as Process
                val out = p.inputStream.bufferedReader().readText()
                val err = p.errorStream.bufferedReader().readText()
                val code = p.waitFor()
                if (out.isNotBlank()) log(out.trim())
                if (err.isNotBlank()) log("ERR: " + err.trim())
                log("[selesai, exit=$code]\n")
            } catch (e: Throwable) {
                log("Gagal: ${e.cause ?: e}\n")
            }
        }
    }
}
