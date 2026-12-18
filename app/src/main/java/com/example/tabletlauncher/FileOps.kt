package com.example.tabletlauncher

import android.os.Environment
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object FileOps {
    // 共有フォルダ（複数）。アプリ起動時/設定変更時に applyRoot() で反映する。
    @Volatile
    private var rootList: List<File>? = null

    /** OTG/USBメモリ等のリムーバブルボリューム（/storage/XXXX-XXXX 形式） */
    private val usbRe = Regex("[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}")

    private fun usbVolumes(): List<File> {
        val out = mutableListOf<File>()
        for (base in listOf("/storage", "/mnt/media_rw")) {
            File(base).listFiles()?.forEach { d ->
                if (d.isDirectory && usbRe.matches(d.name)) {
                    runCatching { d.canonicalFile }.getOrNull()
                        ?.takeIf { it.canRead() }
                        ?.let { out.add(it) }
                }
            }
        }
        return out.distinct()
    }

    fun isUsbVolume(f: File): Boolean =
        usbRe.matches(f.name) &&
            (f.path.startsWith("/storage/") || f.path.startsWith("/mnt/media_rw/"))

    /** 共有フォルダ一覧（未設定時は内蔵ストレージ）＋ 接続中のUSBボリューム */
    val roots: List<File>
        get() {
            val base = rootList ?: listOf(Environment.getExternalStorageDirectory())
            return (base + usbVolumes()).distinct()
        }

    /** 先頭の共有フォルダ（相対パスの基準） */
    val root: File
        get() = (rootList ?: listOf(Environment.getExternalStorageDirectory())).first()

    fun applyRoot(c: android.content.Context) {
        val shared = Prefs.sharedFolders(c)
        val paths = if (shared.isNotEmpty()) shared
        else listOf(Prefs.storageRoot(c).ifBlank {
            Environment.getExternalStorageDirectory().absolutePath
        })
        val list = paths.mapNotNull { p ->
            runCatching { File(p).canonicalFile }.getOrNull()
                ?.takeIf { it.isDirectory }
        }.distinct()
        rootList = list.ifEmpty { null }
    }

    /**
     * 相対パスは先頭の共有フォルダ基準、"/"始まりは絶対パスとして
     * いずれかの共有フォルダ配下かを検証する。
     */
    fun resolve(rel: String): File {
        val f = if (rel.startsWith("/")) File(rel) else File(root, rel)
        val canon = f.canonicalFile
        if (roots.none { r ->
                canon.path == r.path || canon.path.startsWith(r.path + File.separator)
            }) {
            throw SecurityException("path outside shared folders")
        }
        return canon
    }

    /** 先頭ルート配下なら相対パス、それ以外は絶対パスを返す */
    fun relOf(f: File): String {
        val canon = f.canonicalFile
        val prim = root.canonicalFile
        return when {
            canon.path == prim.path -> ""
            canon.path.startsWith(prim.path + File.separator) ->
                canon.path.substring(prim.path.length + 1)
            else -> canon.path
        }
    }

    data class Entry(
        val name: String,
        val path: String,
        val isDir: Boolean,
        val size: Long,
        val mtime: Long,
        val apath: String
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
                mtime = it.lastModified(),
                apath = it.canonicalFile.path
            )
        }.sortedWith(compareByDescending<Entry> { it.isDir }.thenBy { it.name.lowercase() })
    }

    /** 全共有フォルダを再帰検索（深さ・件数制限あり） */
    fun search(q: String, showHidden: Boolean, maxResults: Int = 40): List<Entry> {
        val needle = q.lowercase()
        val out = mutableListOf<Entry>()
        var visited = 0
        fun walk(dir: File, depth: Int) {
            if (out.size >= maxResults || depth > 6 || visited > 20000) return
            val files = dir.listFiles() ?: return
            visited += files.size
            for (f in files) {
                if (out.size >= maxResults || visited > 20000) return
                if (!showHidden && f.name.startsWith(".")) continue
                if (f.name.lowercase().contains(needle)) {
                    out.add(Entry(
                        name = f.name,
                        path = relOf(f),
                        isDir = f.isDirectory,
                        size = if (f.isDirectory) 0L else f.length(),
                        mtime = f.lastModified(),
                        apath = f.canonicalFile.path))
                }
                if (f.isDirectory) walk(f, depth + 1)
            }
        }
        roots.forEach { walk(it, 0) }
        return out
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

    /** パスがいずれかの共有ルートの .trash 内にあるか */
    private fun inTrash(f: File): Boolean {
        val canon = f.canonicalFile.path
        return roots.any { r ->
            val rp = r.canonicalFile.path + File.separator
            canon.startsWith(rp) && canon.substring(rp.length).split(File.separator)
                .contains(".trash")
        }
    }

    /**
     * 削除＝ゴミ箱への移動。対象を含む共有ルート直下の .trash/ に
     * タイムスタンプ付きで移動する。既に .trash 内なら完全削除。
     */
    fun delete(relPath: String) {
        val f = resolve(relPath)
        if (f == root.canonicalFile) throw SecurityException("cannot delete root")
        if (inTrash(f)) {
            if (f.isDirectory) f.deleteRecursively()
            else if (!f.delete()) throw java.io.IOException("delete failed")
            return
        }
        trash(relPath)
    }

    /** ファイル/フォルダを .trash へ移動して移動先を返す */
    fun trash(relPath: String): File {
        val f = resolve(relPath)
        if (f == root.canonicalFile) throw SecurityException("cannot delete root")
        // 対象を含む共有ルートを特定（USBメモリは同一ボリューム内で移動）
        val containing = roots.firstOrNull { r ->
            val rp = r.canonicalFile.path
            f.canonicalFile.path == rp || f.canonicalFile.path.startsWith(rp + File.separator)
        } ?: throw SecurityException("path outside shared folders")
        val trashDir = File(containing, ".trash")
        trashDir.mkdirs()
        val ts = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        var dest = File(trashDir, "${ts}_${f.name}")
        var i = 1
        while (dest.exists()) { dest = File(trashDir, "${ts}_${i}_${f.name}"); i++ }
        if (!f.renameTo(dest)) {
            // 別ボリューム等でrename不可ならコピー＋削除
            if (f.isDirectory) {
                f.copyRecursively(dest, overwrite = false)
                f.deleteRecursively()
            } else {
                f.copyTo(dest, overwrite = false)
                if (!f.delete()) throw java.io.IOException("move failed")
            }
        }
        return dest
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
