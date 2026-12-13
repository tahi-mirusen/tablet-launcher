package com.example.tabletlauncher

import android.os.Environment
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object FileOps {
    // 設定で変更可能なルート。アプリ起動時/設定変更時に applyRoot() で反映する。
    @Volatile
    var rootOverride: File? = null

    val root: File
        get() = rootOverride ?: Environment.getExternalStorageDirectory()

    fun applyRoot(c: android.content.Context) {
        val p = Prefs.storageRoot(c)
        rootOverride = if (p.isBlank()) null else runCatching { File(p).canonicalFile }.getOrNull()
    }

    fun resolve(rel: String): File {
        val base = root.canonicalFile
        val f = if (rel.isBlank()) base else File(base, rel)
        val canon = f.canonicalFile
        if (canon.path != base.path && !canon.path.startsWith(base.path + File.separator)) {
            throw SecurityException("path outside root")
        }
        return canon
    }

    fun relOf(f: File): String =
        f.canonicalFile.relativeTo(root.canonicalFile).path

    data class Entry(
        val name: String,
        val path: String,
        val isDir: Boolean,
        val size: Long,
        val mtime: Long
    )

    fun list(rel: String, showHidden: Boolean = true): List<Entry> {
        val dir = resolve(rel)
        val files = dir.listFiles() ?: return emptyList()
        return files.filter { showHidden || !it.name.startsWith(".") }.map {
            Entry(
                name = it.name,
                path = relOf(it),
                isDir = it.isDirectory,
                size = if (it.isDirectory) 0L else it.length(),
                mtime = it.lastModified()
            )
        }.sortedWith(compareByDescending<Entry> { it.isDir }.thenBy { it.name.lowercase() })
    }

    fun mkdir(relDir: String, name: String): File {
        val dir = resolve(relDir)
        val f = File(dir, sanitize(name))
        if (!f.mkdirs() && !f.isDirectory) throw java.io.IOException("mkdir failed")
        return f
    }

    fun rename(relPath: String, newName: String): File {
        val f = resolve(relPath)
        val target = File(f.parentFile, sanitize(newName))
        if (!f.renameTo(target)) throw java.io.IOException("rename failed")
        return target
    }

    fun delete(relPath: String) {
        val f = resolve(relPath)
        if (f == root.canonicalFile) throw SecurityException("cannot delete root")
        if (f.isDirectory) {
            f.deleteRecursively()
        } else if (!f.delete()) {
            throw java.io.IOException("delete failed")
        }
    }

    private fun sanitize(name: String): String {
        val n = name.trim().replace(Regex("[/\\\\]"), "_")
        if (n.isEmpty() || n == "." || n == "..") throw IllegalArgumentException("invalid name")
        return n
    }

    fun formatSize(bytes: Long): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "${bytes / 1024} KB"
        bytes < 1024L * 1024 * 1024 -> "${"%.1f".format(bytes / 1048576.0)} MB"
        else -> "${"%.1f".format(bytes / 1073741824.0)} GB"
    }

    fun formatTime(mtime: Long): String =
        SimpleDateFormat("MM/dd HH:mm", Locale.getDefault()).format(Date(mtime))
}
