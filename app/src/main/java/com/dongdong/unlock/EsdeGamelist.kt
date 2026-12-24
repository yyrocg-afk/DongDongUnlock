package com.dongdong.unlock

import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler

/**
 * 1.8.9 (085): ES-DE keeps the display name of every game in `gamelists/<system>/gamelist.xml`, but
 * the carousel only ever used the cover file name. The parser is deliberately defensive — ES-DE
 * writes these files itself, so a half-written or oversized one must never take the scan down:
 * everything is read as text that happens to contain XML, and any failure yields an empty table.
 *
 * Only `<game>` entries count; `<folder>` entries describe directories and would otherwise map a
 * folder name onto a cover. The key is the basename without extension, lowercased, so it matches
 * covers and ROMs regardless of where ES-DE put them.
 */
internal object EsdeGamelist {

    private const val TAG = "TripleUnlock"
    private const val MAX_BYTES = 20L * 1024L * 1024L

    /** mtime → table, so a scan that reuses the ES-DE unit still reads each file once. */
    private val cache = ConcurrentHashMap<String, Pair<Long, Map<String, String>>>()

    /** basename(lowercased, no extension) → display name. Empty map when the file is unusable. */
    fun names(file: File): Map<String, String> {
        val path = file.absolutePath
        if (!file.isFile) {
            cache.remove(path)
            log("media| gamelist missing $path")
            return emptyMap()
        }
        val stamp = file.lastModified()
        cache[path]?.let { (cachedStamp, table) -> if (cachedStamp == stamp) return table }
        if (file.length() > MAX_BYTES) {
            log("media| gamelist too big bytes=${file.length()} $path")
            cache[path] = stamp to emptyMap()
            return emptyMap()
        }
        val table = runCatching { parse(file) }.getOrElse { error ->
            log("media| gamelist broken $path ${error.javaClass.simpleName}")
            emptyMap()
        }
        cache[path] = stamp to table
        log("media| gamelist names=${table.size} file=$path")
        return table
    }

    /** Drops the cached table for [file]; used when the settings change the root. */
    fun forget(file: File) {
        cache.remove(file.absolutePath)
    }

    private fun parse(file: File): Map<String, String> {
        val handler = GameHandler()
        val factory = SAXParserFactory.newInstance().apply {
            isNamespaceAware = false
            isValidating = false
        }
        factory.newSAXParser().parse(file, handler)
        return handler.result()
    }

    private class GameHandler : DefaultHandler() {
        private val table = HashMap<String, String>()
        private var inGame = false
        private var text = StringBuilder()
        private var path = ""
        private var name = ""
        private var closing = ""

        override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes?) {
            when (qName?.lowercase(Locale.ROOT)) {
                "game" -> {
                    inGame = true
                    path = ""
                    name = ""
                }
                "path", "name" -> if (inGame) {
                    closing = qName!!.lowercase(Locale.ROOT)
                    text = StringBuilder()
                }
            }
        }

        override fun characters(ch: CharArray?, start: Int, length: Int) {
            if (closing.isEmpty() || ch == null) return
            text.append(ch, start, length)
        }

        override fun endElement(uri: String?, localName: String?, qName: String?) {
            val tag = qName?.lowercase(Locale.ROOT) ?: return
            when (tag) {
                "path", "name" -> if (tag == closing) {
                    val value = text.toString().trim()
                    if (tag == "path") path = value else name = value
                    closing = ""
                }
                "game" -> {
                    // A name-less entry is common (ES-DE only writes what the scraper filled in).
                    if (name.isNotEmpty() && path.isNotEmpty()) {
                        table.putIfAbsent(keyOf(path), name)
                    }
                    inGame = false
                }
            }
        }

        fun result(): Map<String, String> = table
    }

    /** `./Roms/GBA - hack/Game.zip` → `game`; same rule as [MediaLibrary]'s rom keys. */
    internal fun keyOf(path: String): String =
        path.substringAfterLast('/').substringBeforeLast('.').trim().lowercase(Locale.ROOT)

    private fun log(message: String) {
        // JVM unit tests have no android.util.Log; a logging failure must never break a scan.
        runCatching { Diag.i(TAG, message) }
    }
}
