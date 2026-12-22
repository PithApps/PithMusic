package com.zariep.pithmusic

import android.app.AlertDialog
import android.content.ClipData
import android.content.Intent
import android.text.format.Formatter
import android.view.View
import android.widget.PopupMenu

const val X_KIND = "filter_kind"
const val X_VAL = "filter_value"

object Actions {
	private val items = intArrayOf(R.string.m_play, R.string.m_shuffle, R.string.m_play_next, R.string.m_add_queue,
		R.string.m_add_playlist, R.string.m_go_artist, R.string.m_go_album, R.string.m_properties, R.string.m_share, R.string.m_delete)

	// [ctx] is the list the track belongs
	fun trackMenu(a: PithActivity, anchor: View, t: Track, ctx: List<Track>, label: String) {
		val m = PopupMenu(a, anchor)
		items.forEach { m.menu.add(0, it, 0, it) }
		m.setOnMenuItemClickListener { mi ->
			val i = ctx.indexOfFirst { it.id == t.id }.coerceAtLeast(0)
			when (mi.itemId) {
				R.string.m_play -> if (ctx === Player.queue) Player.play(i) else Player.playList(ctx, i, label)
				R.string.m_shuffle -> Player.playList(ctx, i, label, true)
				R.string.m_play_next -> { Player.playNext(t); a.toast(R.string.added_next) }
				R.string.m_add_queue -> { Player.addToQueue(t); a.toast(R.string.added_queue) }
				R.string.m_add_playlist -> addToPlaylist(a, listOf(t))
				R.string.m_go_artist -> goTo(a, "artist", t.artist)
				R.string.m_go_album -> goTo(a, "album", t.albumId.toString())
				R.string.m_properties -> properties(a, t)
				R.string.m_share -> share(a, listOf(t))
				R.string.m_delete -> a.deleteTrack(t)
			}
			true
		}
		m.show()
	}

	private fun goTo(a: PithActivity, kind: String, v: String) = a.startActivity(
		Intent(a, MainActivity::class.java).putExtra(X_KIND, kind).putExtra(X_VAL, v)
			.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))

	// also used by the selection menu
	fun playNext(a: PithActivity, ts: List<Track>, label: String) {
		if (Player.queue.isEmpty()) Player.playList(ts, 0, label) else ts.asReversed().forEach { Player.playNext(it) }
		a.toast(R.string.added_next)
	}

	fun addToQueue(a: PithActivity, ts: List<Track>, label: String) {
		if (Player.queue.isEmpty()) Player.playList(ts, 0, label) else ts.forEach { Player.addToQueue(it) }
		a.toast(R.string.added_queue)
	}

	fun addToPlaylist(a: PithActivity, ts: List<Track>) {
		val names = Playlists.all(a.prefs).keys.toList()
		val labels = (names + a.getString(R.string.new_playlist)).toTypedArray()
		fun add(n: String) { ts.forEach { Playlists.add(a.prefs, n, it.id) }; a.toast(R.string.added_playlist, n) }
		AlertDialog.Builder(a).setTitle(R.string.m_add_playlist).setItems(labels) { _, i ->
			if (i < names.size) add(names[i])
			else a.ask(R.string.new_playlist, R.string.playlist_name, R.string.create) { add(it) }
		}.show()
	}

	private fun properties(a: PithActivity, t: Track) {
		val msg = listOf(R.string.p_title to t.title, R.string.p_artist to t.artist, R.string.p_album to t.album,
			R.string.p_duration to fmt(t.duration), R.string.p_size to Formatter.formatFileSize(a, t.size),
			R.string.p_type to t.mime, R.string.p_path to t.path)
			.joinToString("\n\n") { (k, v) -> a.getString(k) + "\n" + v }
		AlertDialog.Builder(a).setTitle(R.string.m_properties).setMessage(msg).setPositiveButton(android.R.string.ok, null).show()
	}

	fun share(a: PithActivity, ts: List<Track>) {
		if (ts.isEmpty()) return
		val uris = ArrayList(ts.map { it.uri })
		val i = if (uris.size == 1) Intent(Intent.ACTION_SEND).setType(ts[0].mime.ifEmpty { "audio/*" }).putExtra(Intent.EXTRA_STREAM, uris[0])
			else Intent(Intent.ACTION_SEND_MULTIPLE).setType("audio/*").putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
		i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
		i.clipData = ClipData.newRawUri("", uris[0]).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
		a.startActivity(Intent.createChooser(i, ts.singleOrNull()?.title))
	}
}
