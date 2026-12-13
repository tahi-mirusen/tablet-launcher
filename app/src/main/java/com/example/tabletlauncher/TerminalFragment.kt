package com.example.tabletlauncher

import android.annotation.SuppressLint
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import android.widget.ToggleButton
import androidx.fragment.app.Fragment
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import kotlin.concurrent.thread

class TerminalFragment : Fragment() {

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var tvOutput: TextView
    private lateinit var etCommand: EditText
    private lateinit var tvStatus: TextView
    private lateinit var toggleRoot: ToggleButton
    private lateinit var toggleLinux: ToggleButton

    private var process: Process? = null
    private var writer: OutputStreamWriter? = null
    private var useRoot = false
    private var useLinux = false

    @SuppressLint("SetTextI18n")
    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        val v = inflater.inflate(R.layout.fragment_terminal, container, false)
        tvOutput = v.findViewById(R.id.tv_output)
        etCommand = v.findViewById(R.id.et_command)
        tvStatus = v.findViewById(R.id.tv_status)
        toggleRoot = v.findViewById(R.id.toggle_root)
        toggleLinux = v.findViewById(R.id.toggle_linux)

        append("ターミナル起動。シェル: sh\n")

        toggleRoot.setOnCheckedChangeListener { _, checked ->
            useRoot = checked
            restartShell()
        }
        toggleLinux.setOnCheckedChangeListener { _, checked ->
            useLinux = checked
            toggleRoot.isEnabled = !checked
            restartShell()
        }
        v.findViewById<Button>(R.id.btn_run).setOnClickListener { runCommand() }
        v.findViewById<Button>(R.id.btn_clear).setOnClickListener {
            tvOutput.text = ""
        }
        v.findViewById<Button>(R.id.btn_kill).setOnClickListener {
            try { process?.destroy() } catch (e: Exception) {}
            append("[強制終了]\n")
        }
        etCommand.setOnEditorActionListener { _, _, _ -> runCommand(); true }

        if (arguments?.getBoolean("linux") == true) {
            useLinux = true
            toggleLinux.isChecked = true
            toggleRoot.isEnabled = false
        }

        startShell()
        return v
    }

    fun applyLinuxArg(args: Bundle) {
        if (args.getBoolean("linux") && view != null && !useLinux) {
            useLinux = true
            toggleLinux.isChecked = true
            toggleRoot.isEnabled = false
            restartShell()
        }
    }

    private fun startShell() {
        killProcess()
        try {
            val pb = when {
                useLinux -> {
                    if (!LinuxManager.isInstalled(requireContext())) {
                        append("[Alpine Linux が未インストールです。設定画面からインストールしてください]\n")
                        useLinux = false
                        toggleLinux.isChecked = false
                        toggleRoot.isEnabled = true
                        startShell()
                        return
                    }
                    LinuxManager.shellBuilder(requireContext())
                }
                useRoot -> ProcessBuilder("su")
                else -> ProcessBuilder("sh")
            }
            if (!useLinux) pb.redirectErrorStream(false)
            val p = pb.start()
            process = p
            writer = OutputStreamWriter(p.outputStream)
            val modeName = when {
                useLinux -> "alpine"
                useRoot -> "su"
                else -> "sh"
            }
            tvStatus.text = "$modeName shell"
            append("$ $modeName\n")

            // watchdog: if process died immediately (e.g. no su), revert
            handler.postDelayed({
                if (useRoot && p.exitValueOrNull() != null) {
                    append("[su が利用できません。sh に切替]\n")
                    useRoot = false
                    toggleRoot.isChecked = false
                    startShell()
                }
            }, 1200)

            pump(p.inputStream, false)
            pump(p.errorStream, true)
        } catch (e: Exception) {
            append("[error] ${e.message}\n")
            if (useRoot) {
                useRoot = false
                toggleRoot.isChecked = false
                startShell()
            }
        }
    }

    private fun restartShell() {
        append("[シェル再起動...]\n")
        startShell()
    }

    private fun killProcess() {
        try {
            writer?.close()
        } catch (e: Exception) {}
        try { process?.destroy() } catch (e: Exception) {}
        process = null
        writer = null
    }

    private fun runCommand() {
        val cmd = etCommand.text.toString()
        if (cmd.isBlank()) return
        val w = writer
        if (w == null || process == null || !procAlive(process!!)) {
            append("[シェル未起動。再起動します...]\n")
            startShell()
            handler.postDelayed({ send(cmd) }, 400)
            etCommand.setText("")
            return
        }
        send(cmd)
        etCommand.setText("")
    }

    private fun send(cmd: String) {
        append("$ $cmd\n")
        try {
            writer?.write(cmd + "\n")
            writer?.flush()
        } catch (e: Exception) {
            append("[書込エラー] ${e.message}\n")
        }
    }

    private fun pump(stream: java.io.InputStream, isErr: Boolean) {
        thread {
            try {
                BufferedReader(InputStreamReader(stream)).useLines { lines ->
                    lines.forEach { line ->
                        append(if (isErr) "[err] $line\n" else "$line\n")
                    }
                }
            } catch (e: Exception) { }
        }
    }

    private fun append(text: String) {
        handler.post {
            if (!isAdded) return@post
            tvOutput.append(text)
            // auto-scroll is implicit since ScrollView wraps; force to bottom:
            (tvOutput.parent.parent as? android.widget.ScrollView)?.fullScroll(View.FOCUS_DOWN)
        }
    }

    // Process.isAlive() は API 26+ のため exitValue() で互換判定
    private fun procAlive(p: Process): Boolean = try {
        p.exitValue()
        false
    } catch (e: IllegalThreadStateException) {
        true
    } catch (e: Exception) {
        false
    }

    private fun Process.exitValueOrNull(): Int? = try {
        exitValue()
    } catch (e: Exception) { null }

    override fun onDestroyView() {
        killProcess()
        super.onDestroyView()
    }
}
