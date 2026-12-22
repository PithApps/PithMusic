package com.zariep.pithmusic

import android.app.AlertDialog
import android.content.ContentUris
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import android.widget.EditText
import android.widget.Toast
import com.zariep.pithlib.theme.ThemedActivity

abstract class PithActivity : ThemedActivity() {
	override val prefs: SharedPreferences by lazy { Store.prefs(this) }

	open fun onLibraryChanged() {}
	open fun onBack(): Boolean = false

	override fun onCreate(b: Bundle?) {
		super.onCreate(b)
		// targetSdk 36+ no longer calls onBackPressed() (unused)
		if (Build.VERSION.SDK_INT >= 33) {
			onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT,
				OnBackInvokedCallback { if (!onBack()) { if (isTaskRoot) moveTaskToBack(true) else finish() } })
		}
	}

	@Deprecated("Deprecated in Java")
	override fun onBackPressed() { if (!onBack()) @Suppress("DEPRECATION") super.onBackPressed() }

	fun toast(res: Int, vararg a: Any) = Toast.makeText(this, getString(res, *a), Toast.LENGTH_SHORT).show()

	fun deleteTrack(t: Track) = deleteMedia(listOf(t.uri), R.string.m_delete, t.title)

	fun deleteTracks(ts: List<Track>) =
		deleteMedia(ts.map { it.uri }, R.string.m_delete, ts.singleOrNull()?.title ?: getString(R.string.n_tracks, ts.size))

	override fun onMediaDeleted(deleted: List<Uri>, failed: Int) {
		deleted.forEach { uri ->
			val id = ContentUris.parseId(uri)
			Library.byId(id)?.let { Library.remove(it) }
			Player.removeTrack(id)
		}
		if (failed > 0) toast(R.string.delete_failed) else toast(R.string.deleted)
		if (deleted.isNotEmpty()) onLibraryChanged()
	}

	fun ask(title: Int, hint: Int, ok: Int, done: (String) -> Unit) {
		val e = EditText(this).apply { setSingleLine(); this.hint = getString(hint) }
		AlertDialog.Builder(this).setTitle(title).setView(e)
			.setPositiveButton(ok) { _, _ -> e.text.toString().trim().takeIf { it.isNotEmpty() }?.let(done) }
			.setNegativeButton(android.R.string.cancel, null).show()
	}

	companion object { const val REQ_PERM = 0x6002 }
}