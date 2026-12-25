package com.zariep.pithmusic

import android.content.ContentUris
import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors

data class Track(
	val id: Long, val title: String, val artist: String, val album: String, val albumId: Long,
	val duration: Int, val size: Long, val path: String, val mime: String, val added: Long, val no: Int
) {
	val uri: Uri get() = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
}

object Library {
	@Volatile var tracks: List<Track> = emptyList()
	private val ex = Executors.newSingleThreadExecutor()

	fun load(c: Context, done: () -> Unit) {
		val app = c.applicationContext
		val h = Handler(Looper.getMainLooper())
		ex.execute {
			val unk = app.getString(R.string.unknown_artist)
			val out = ArrayList<Track>()
			val m = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
			val proj = arrayOf(
				MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST,
				MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.ALBUM_ID, MediaStore.Audio.Media.DURATION,
				MediaStore.Audio.Media.SIZE, MediaStore.Audio.Media.DATA, MediaStore.Audio.Media.MIME_TYPE,
				MediaStore.Audio.Media.DATE_ADDED, MediaStore.Audio.Media.TRACK
			)
			try {
				app.contentResolver.query(m, proj, "${MediaStore.Audio.Media.IS_MUSIC}!=0 AND ${MediaStore.Audio.Media.DURATION}>0", null, null)?.use { q ->
					while (q.moveToNext()) {
						val artist = q.getString(2)?.takeIf { it != "<unknown>" } ?: unk
						out.add(Track(q.getLong(0), q.getString(1) ?: "", artist, q.getString(3) ?: "", q.getLong(4),
							q.getInt(5), q.getLong(6), q.getString(7) ?: "", q.getString(8) ?: "", q.getLong(9), q.getInt(10)))
					}
				}
			} catch (e: SecurityException) { /* no permission yet */ }
			tracks = out
			h.post(done)
		}
	}

	// queued behind any pending load, so [task] sees a loaded library
	fun background(task: () -> Unit) = ex.execute(task)

	fun remove(t: Track) { tracks = tracks.filter { it.id != t.id } }
	fun byId(id: Long) = tracks.firstOrNull { it.id == id }
}

object Playlists {
	private const val K = "playlists_json"

	fun all(p: SharedPreferences): LinkedHashMap<String, MutableList<Long>> {
		val out = LinkedHashMap<String, MutableList<Long>>()
		try {
			val o = JSONObject(p.getString(K, "{}") ?: "{}")
			for (n in o.keys()) {
				val a = o.getJSONArray(n)
				out[n] = MutableList(a.length()) { a.getLong(it) }
			}
		} catch (e: Exception) { }
		return out
	}

	fun add(p: SharedPreferences, name: String, id: Long) {
		val m = all(p)
		val l = m.getOrPut(name) { ArrayList() }
		if (id !in l) l.add(id)
		save(p, m)
	}

	fun create(p: SharedPreferences, name: String, ids: List<Long>): String {
		val m = all(p)
		var n = name
		var i = 2
		while (n in m) n = "$name (${i++})"
		m[n] = ids.toMutableList()
		save(p, m)
		return n
	}

	private fun save(p: SharedPreferences, m: Map<String, List<Long>>) {
		val o = JSONObject()
		m.forEach { (k, v) -> o.put(k, JSONArray(v)) }
		p.edit().putString(K, o.toString()).apply()
	}

	fun tracks(p: SharedPreferences, name: String): List<Track> =
		all(p)[name].orEmpty().mapNotNull { Library.byId(it) }
}
