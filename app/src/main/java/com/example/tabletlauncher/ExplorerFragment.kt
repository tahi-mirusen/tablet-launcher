package com.example.tabletlauncher

import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.fragment.app.Fragment
import java.io.File

class ExplorerFragment : Fragment() {

    private var currentPath = ""
    private lateinit var listView: ListView
    private lateinit var tvPath: TextView
    private var entries: List<FileOps.Entry> = emptyList()

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        val v = inflater.inflate(R.layout.fragment_explorer, container, false)
        listView = v.findViewById(R.id.list_files)
        tvPath = v.findViewById(R.id.tv_path)

        v.findViewById<View>(R.id.btn_up).setOnClickListener {
            if (currentPath.isNotEmpty()) {
                currentPath = FileOps.resolve(currentPath).parentFile
                    ?.let { FileOps.relOf(it) } ?: ""
                reload()
            }
        }
        v.findViewById<View>(R.id.btn_refresh).setOnClickListener { reload() }
        v.findViewById<View>(R.id.btn_mkdir).setOnClickListener { promptName("新規フォルダ") { name ->
            try {
                FileOps.mkdir(currentPath, name)
                reload()
            } catch (e: Exception) { toast(e.message) }
        } }

        listView.setOnItemClickListener { _, _, pos, _ ->
            val e = entries[pos]
            if (e.isDir) {
                currentPath = e.path
                reload()
            } else {
                openFile(e.path)
            }
        }
        listView.setOnItemLongClickListener { _, _, pos, _ ->
            val e = entries[pos]
            val items = arrayOf("名前変更", "削除")
            AlertDialog.Builder(requireContext())
                .setTitle(e.name)
                .setItems(items) { _, which ->
                    when (which) {
                        0 -> promptName("名前変更") { name ->
                            try { FileOps.rename(e.path, name); reload() }
                            catch (ex: Exception) { toast(ex.message) }
                        }
                        1 -> AlertDialog.Builder(requireContext())
                            .setMessage("${e.name} を削除しますか？")
                            .setPositiveButton("削除") { _, _ ->
                                try { FileOps.delete(e.path); reload() }
                                catch (ex: Exception) { toast(ex.message) }
                            }
                            .setNegativeButton("キャンセル", null)
                            .show()
                    }
                }
                .show()
            true
        }
        return v
    }

    override fun onResume() {
        super.onResume()
        reload()
    }

    private fun reload() {
        try {
            entries = FileOps.list(currentPath, Prefs.showHidden(requireContext()))
        } catch (e: Exception) {
            entries = emptyList()
            toast(e.message)
        }
        tvPath.text = "/sdcard/" + currentPath
        val display = entries.map {
            (if (it.isDir) "[DIR] " else "     ") + it.name +
                if (it.isDir) "" else "  (" + FileOps.formatSize(it.size) + ")"
        }
        listView.adapter = ArrayAdapter(requireContext(), android.R.layout.simple_list_item_1, display)
    }

    private fun openFile(relPath: String) {
        try {
            val f = FileOps.resolve(relPath)
            val uri = FileProvider.getUriForFile(
                requireContext(), "${requireContext().packageName}.fileprovider", f)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "*/*")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
        } catch (e: Exception) {
            toast("このファイルを開けるアプリがありません")
        }
    }

    private fun promptName(title: String, onOk: (String) -> Unit) {
        val et = EditText(requireContext())
        AlertDialog.Builder(requireContext())
            .setTitle(title)
            .setView(et)
            .setPositiveButton("OK") { _, _ ->
                val n = et.text.toString()
                if (n.isNotBlank()) onOk(n) else toast("名前が空です")
            }
            .setNegativeButton("キャンセル", null)
            .show()
    }

    private fun toast(msg: String?) {
        Toast.makeText(requireContext(), msg ?: "error", Toast.LENGTH_SHORT).show()
    }
}
