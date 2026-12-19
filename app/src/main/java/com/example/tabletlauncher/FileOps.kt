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

    private val TEXT_SEARCH_EXT = setOf(
        "txt","md","json","xml","csv","log","html","htm","js","ts","css","kt","java",
        "py","sh","yml","yaml","ini","cfg","toml","env","gitignore","sql","c","cpp","h")

    /** テキストファイルの中身検索。マッチしたファイルとスニペットを返す */
    fun searchContent(q: String, showHidden: Boolean, maxResults: Int = 30): List<Pair<Entry, String>> {
        val needle = q.lowercase()
        val out = mutableListOf<Pair<Entry, String>>()
        var visited = 0
        fun walk(dir: File, depth: Int) {
            if (out.size >= maxResults || depth > 6 || visited > 20000) return
            val files = dir.listFiles() ?: return
            visited += files.size
            for (f in files) {
                if (out.size >= maxResults || visited > 20000) return
                if (!showHidden && f.name.startsWith(".")) continue
                if (f.isDirectory) { walk(f, depth + 1); continue }
                val ext = f.extension.lowercase()
                if (ext !in TEXT_SEARCH_EXT && !f.name.contains(".")) continue
                if (f.length() < 32 || f.length() > 512 * 1024) continue
                try {
                    val head = f.inputStream().use { ins ->
                        val buf = ByteArray(64 * 1024)
                        val n = ins.read(buf)
                        if (n <= 0) "" else String(buf, 0, n, Charsets.UTF_8)
                    }
                    val idx = head.lowercase().indexOf(needle)
                    if (idx >= 0) {
                        val snip = head.substring(maxOf(0, idx - 30),
                            minOf(head.length, idx + needle.length + 60))
                            .replace("\n", " ").replace("\r", " ")
                        out.add(Entry(
                            name = f.name, path = relOf(f), isDir = false,
                            size = f.length(), mtime = f.lastModified(),
                            apath = f.canonicalFile.path) to snip)
                    }
                } catch (e: Exception) { }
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
        // 元パスは絶対パスで記録（共有ルートが複数・USBでも確実に復元できる）
        recordTrash(trashDir, dest.name, f.canonicalFile.path)
        return dest
    }

    private fun trashIndexFile(trashDir: File) = File(trashDir, ".index.json")

    /** ゴミ箱アイテムの元パスを index.json に記録（trashName -> 元の相対パス） */
    private fun recordTrash(trashDir: File, trashName: String, origRel: String) {
        try {
            val idx = trashIndex(trashDir)
            idx.put(trashName, origRel)
            trashIndexFile(trashDir).writeText(idx.toString())
        } catch (e: Exception) { }
    }

    private fun trashIndex(trashDir: File): org.json.JSONObject {
        return try {
            org.json.JSONObject(trashIndexFile(trashDir).readText())
        } catch (e: Exception) { org.json.JSONObject() }
    }

    /** ゴミ箱内アイテムの元パス（無ければnull） */
    fun trashOrig(relPath: String): String? {
        val f = resolve(relPath)
        val trashDir = f.parentFile ?: return null
        if (trashDir.name != ".trash") return null
        return trashIndex(trashDir).optString(f.name).ifBlank { null }
    }

    /** ゴミ箱から元の場所へ復元。戻り値は復元先 */
    fun restore(relPath: String): File {
        val f = resolve(relPath)
        val trashDir = f.parentFile ?: throw IllegalArgumentException("not in trash")
        if (trashDir.name != ".trash") throw IllegalArgumentException("not in trash")
        val origRel = trashOrig(relPath)
            ?: throw IllegalStateException("original path unknown")
        // 元の共有ルートを特定（記録は相対パス＝プライマリルート基準、絶対パスもあり得る）
        val dest = if (origRel.startsWith("/")) {
            val df = File(origRel).canonicalFile
            if (roots.none { r ->
                    val rp = r.canonicalFile.path
                    df.path == rp || df.path.startsWith(rp + File.separator)
                }) throw SecurityException("restore target outside shared folders")
            df
        } else {
            File(root, origRel).canonicalFile
        }
        dest.parentFile?.mkdirs()
        var target = dest
        var i = 1
        while (target.exists()) {
            val n = f.name.substringAfter('_', f.name)
            target = File(dest.parentFile, "${dest.nameWithoutExtension}_$i.${dest.extension}")
            if (dest.extension.isEmpty()) target = File(dest.parentFile, "${dest.name}_$i")
            i++
        }
        if (!f.renameTo(target)) {
            if (f.isDirectory) {
                f.copyRecursively(target, overwrite = false)
                f.deleteRecursively()
            } else {
                f.copyTo(target, overwrite = false)
                if (!f.delete()) throw java.io.IOException("restore failed")
            }
        }
        // indexからエントリ削除
        try {
            val idx = trashIndex(trashDir)
            idx.remove(f.name)
            trashIndexFile(trashDir).writeText(idx.toString())
        } catch (e: Exception) { }
        return target
    }

    /** ゴミ箱を空にする（.trash 内の全アイテムを完全削除。indexも削除） */
    fun emptyTrash(relPath: String) {
        val d = resolve(relPath)
        if (d.name != ".trash" || !d.isDirectory)
            throw IllegalArgumentException("not a trash folder")
        d.listFiles()?.forEach {
            if (it.name == ".index.json") it.delete()
            else if (it.isDirectory) it.deleteRecursively() else it.delete()
        }
    }

    /** 全共有ルートの .trash で days 日より古いアイテムを完全削除。削除数を返す */
    fun purgeTrash(days: Int): Int {
        if (days <= 0) return 0
        val cutoff = System.currentTimeMillis() - days * 86_400_000L
        var n = 0
        roots.forEach { r ->
            val td = File(r, ".trash")
            if (!td.isDirectory) return@forEach
            val removed = mutableListOf<String>()
            td.listFiles()?.forEach { f ->
                if (f.name == ".index.json") return@forEach
                if (f.lastModified() < cutoff) {
                    if (f.isDirectory) f.deleteRecursively() else f.delete()
                    removed.add(f.name); n++
                }
            }
            if (removed.isNotEmpty()) {
                try {
                    val idxFile = File(td, ".index.json")
                    val idx = org.json.JSONObject(idxFile.readText())
                    removed.forEach { idx.remove(it) }
                    idxFile.writeText(idx.toString())
                } catch (e: Exception) { }
            }
        }
        return n
    }

    /** ディレクトリ使用量（上限エントリ数で打ち切り） */
    fun dirSize(dir: File, maxEntries: Int = 200_000): Long {
        var total = 0L
        var visited = 0
        val stack = ArrayDeque<File>()
        stack.add(dir)
        while (stack.isNotEmpty() && visited < maxEntries) {
            val f = stack.removeLast()
            val kids = f.listFiles() ?: continue
            for (k in kids) {
                visited++
                if (k.isDirectory) stack.add(k)
                else total += k.length()
                if (visited >= maxEntries) break
            }
        }
        return total
    }

    /** 複数ファイルの一括リネーム。mode: seq=連番, pre=接頭辞, suf=接尾辞 */
    fun renameMulti(paths: List<String>, mode: String, value: String): Int {
        var n = 0
        paths.forEachIndexed { idx, p ->
            val f = resolve(p)
            if (!f.isFile) return@forEachIndexed
            val ext = f.extension
            val base = f.nameWithoutExtension
            val nn = when (mode) {
                "pre" -> value + f.name
                "suf" -> if (ext.isEmpty()) f.name + value else "$base$value.$ext"
                else -> { // seq: name_001.ext
                    val num = "%03d".format(idx + 1)
                    if (ext.isEmpty()) "${f.name}_$num"
                    else "${f.nameWithoutExtension}_$num.$ext"
                }
            }
            val target = File(f.parentFile, sanitize(nn))
            if (target == f || target.exists()) return@forEachIndexed
            if (f.renameTo(target)) n++
        }
        return n
    }

    /** 複数ファイル/フォルダを別フォルダへ移動。同名は連番を付ける */
    fun move(paths: List<String>, destRel: String): Int {
        val dest = resolve(destRel)
        if (!dest.isDirectory) throw IllegalArgumentException("destination is not a directory")
        var n = 0
        for (p in paths) {
            val f = resolve(p)
            if (f == dest.canonicalFile) continue
            var target = File(dest, f.name)
            var i = 1
            while (target.exists()) {
                val base = f.nameWithoutExtension
                val ext = f.extension
                target = File(dest, if (ext.isEmpty()) "${base}_$i" else "${base}_$i.$ext")
                i++
            }
            if (!f.renameTo(target)) {
                if (f.isDirectory) {
                    f.copyRecursively(target, overwrite = false)
                    f.deleteRecursively()
                } else {
                    f.copyTo(target, overwrite = false)
                    if (!f.delete()) throw java.io.IOException("move failed")
                }
            }
            n++
        }
        return n
    }

    /** 複数ファイル/フォルダを別フォルダへコピー。同名は連番を付ける */
    fun copy(paths: List<String>, destRel: String): Int {
        val dest = resolve(destRel)
        if (!dest.isDirectory) throw IllegalArgumentException("destination is not a directory")
        var n = 0
        for (p in paths) {
            val f = resolve(p)
            if (f == dest.canonicalFile) continue
            var target = File(dest, f.name)
            var i = 1
            while (target.exists()) {
                val base = f.nameWithoutExtension
                val ext = f.extension
                target = File(dest, if (ext.isEmpty()) "${base}_$i" else "${base}_$i.$ext")
                i++
            }
            if (f.isDirectory) f.copyRecursively(target, overwrite = false)
            else f.copyTo(target, overwrite = false)
            n++
        }
        return n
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
