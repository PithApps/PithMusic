package com.zariep.pithmusic

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.text.Normalizer
import kotlin.math.abs

// very simple m3u to plain (android doesn't have a m3u parser)
object M3u {
	const val MIME = "audio/x-mpegurl"
	val OPEN_TYPES = arrayOf(MIME, "audio/mpegurl", "application/x-mpegurl", "application/vnd.apple.mpegurl",
		"application/octet-stream") // some file managers don't know the m3u type
	private const val MAX_BYTES = 4 shl 20

	class Result(val name: String, val ids: List<Long>, val total: Int)
	private class Entry(val path: String, val seconds: Int?)

	// call off the main thread
	fun read(c: Context, uri: Uri, lib: List<Track>, fallbackName: String): Result {
		val entries = parse(decode(bytes(c, uri)))
		val byPath = HashMap<String, Track>()
		val byFile = HashMap<String, MutableList<Track>>()
		lib.forEach { t ->
			val p = norm(t.path)
			byPath[p] = t
			byFile.getOrPut(p.substringAfterLast('/')) { ArrayList() }.add(t)
		}
		val byUri = lib.associateBy { it.uri.toString() }
		val found = entries.mapNotNull { e ->
			byUri[e.path] ?: norm(toPath(e.path)).let { p -> byPath[p] ?: closest(p, e.seconds, byFile) }
		}
		val name = displayName(c, uri)?.substringBeforeLast('.')?.trim()
		return Result(if (name.isNullOrEmpty()) fallbackName else name, found.map { it.id }.distinct(), entries.size)
	}

	// call off the main thread
	fun write(c: Context, uri: Uri, tracks: List<Track>) {
		val text = StringBuilder("#EXTM3U\n")
		tracks.filter { it.path.isNotEmpty() }.forEach { t ->
			val info = "${t.artist} - ${t.title}".replace('\n', ' ').replace('\r', ' ')
			text.append("#EXTINF:").append(t.duration / 1000).append(',').append(info).append('\n')
			text.append(t.path).append('\n')
		}
		val out = c.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("cannot open $uri")
		out.use { it.write(text.toString().toByteArray(Charsets.UTF_8)) }
	}

	fun fileName(playlist: String) = playlist.replace(Regex("[\\\\/:*?\"<>|]"), "_") + ".m3u"

	private fun bytes(c: Context, uri: Uri): ByteArray {
		val input = c.contentResolver.openInputStream(uri) ?: throw IOException("cannot open $uri")
		return input.use {
			val out = ByteArrayOutputStream()
			val buf = ByteArray(8192)
			while (true) {
				val n = it.read(buf)
				if (n < 0) break
				out.write(buf, 0, n)
				if (out.size() > MAX_BYTES) throw IOException("file too large")
			}
			out.toByteArray()
		}
	}

	private fun decode(b: ByteArray): String = try {
		Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(b)).toString()
	} catch (e: CharacterCodingException) {
		String(b, Charset.forName("windows-1252"))
	}.removePrefix("\uFEFF")

	private fun parse(text: String): List<Entry> {
		val out = ArrayList<Entry>()
		var seconds: Int? = null
		text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.forEach { line ->
			if (line.startsWith("#")) {
				if (line.startsWith("#EXTINF:", true))
					seconds = line.substring(8).substringBefore(',').trim().substringBefore(' ').toIntOrNull()
			} else {
				out.add(Entry(line, seconds))
				seconds = null
			}
		}
		return out
	}

	private fun toPath(s: String): String = when {
		s.startsWith("file://", true) -> Uri.parse(s).path ?: s
		'/' !in s -> s.replace('\\', '/') // Windows style
		else -> s
	}

	private fun norm(s: String) = Normalizer.normalize(s, Normalizer.Form.NFC).lowercase()

	private fun closest(path: String, seconds: Int?, byFile: Map<String, List<Track>>): Track? {
		val want = path.split('/').asReversed()
		val same = byFile[want[0]] ?: return null
		fun score(t: Track): Int {
			val have = norm(t.path).split('/').asReversed()
			var n = 0
			while (n < want.size && n < have.size && want[n] == have[n]) n++
			return n
		}
		val top = same.maxOf { score(it) }
		val best = same.filter { score(it) == top }
		return best.firstOrNull { seconds != null && abs(it.duration / 1000 - seconds) <= 2 } ?: best[0]
	}

	private fun displayName(c: Context, uri: Uri): String? = try {
		c.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
			?.use { if (it.moveToFirst()) it.getString(0) else null }
	} catch (e: Exception) { null }
}
