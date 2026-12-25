package com.zariep.pithmusic

import android.Manifest
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.inputmethod.InputMethodManager
import android.widget.*
import com.zariep.pithlib.theme.AboutDialog
import com.zariep.pithlib.theme.FloatingSelMenu
import com.zariep.pithlib.theme.PithIcon
import kotlin.math.abs

class MainActivity : PithActivity() {
	private class Item(val title: String, val sub: String, val art: Track?, val track: Track?, val hay: String, val playlist: String? = null, val click: () -> Unit = {})

	private val allTabs = listOf("songs", "albums", "artists", "playlists")
	private val tabName = mapOf("songs" to R.string.tab_songs, "albums" to R.string.tab_albums,
		"artists" to R.string.tab_artists, "playlists" to R.string.tab_playlists)

	private lateinit var tabs: List<String>
	private var tab = "songs"
	private var fKind: String? = null
	private var fVal = ""
	private var query = ""
	private var items = listOf<Item>()
	private var loading = true
	private var exportName: String? = null // playlist waiting for the save dialog
	private val selected = HashSet<Long>() // track ids
	private lateinit var selMenu: FloatingSelMenu

	private lateinit var list: ListView
	private lateinit var listBox: FrameLayout
	private var downX = 0f
	private var downY = 0f
	private var tracking = false // this touch may still turn into a tab swipe
	private var swiping = false // it did: the list no longer receives it
	private lateinit var adapter: RowAdapter
	private lateinit var tabRow: LinearLayout
	private lateinit var tabScroll: HorizontalScrollView
	private lateinit var searchBox: EditText
	private lateinit var filterBar: TextView
	private lateinit var empty: TextView
	private lateinit var mini: MiniPlayer
	private val pl: () -> Unit = { mini.refresh(); list.invalidateViews() }

	override fun layoutSig() = allTabs.filter { prefs.getBoolean("tab_$it", true) }.joinToString() + prefs.getString("ctrl_main", "bottom")
	override fun onLibraryChanged() = rebuild()

	override fun onCreate(b: Bundle?) {
		super.onCreate(b)
		tabs = allTabs.filter { prefs.getBoolean("tab_$it", true) }.ifEmpty { listOf("songs") }
		tab = b?.getString("tab") ?: tabs[0]
		if (tab !in tabs) tab = tabs[0]
		fKind = b?.getString("fk"); fVal = b?.getString("fv") ?: ""
		exportName = b?.getString("export")
		buildUi()
		handleIntent(intent)
		ensurePerm()
	}

	override fun onSaveInstanceState(o: Bundle) { super.onSaveInstanceState(o); o.putString("tab", tab); o.putString("fk", fKind); o.putString("fv", fVal); o.putString("export", exportName) }
	override fun onNewIntent(i: Intent) { super.onNewIntent(i); setIntent(i); handleIntent(i) }
	override fun onStart() { super.onStart(); Player.listen(pl); pl() }
	override fun onStop() { super.onStop(); Player.unlisten(pl) }

	private fun handleIntent(i: Intent) {
		val k = i.getStringExtra(X_KIND) ?: return
		i.removeExtra(X_KIND)
		setSearch(false); setFilter(k, i.getStringExtra(X_VAL) ?: "")
	}

	// UI //
	private fun buildUi() {
		val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(p.bg) }

		// top bar: tabs instead of the app title, then search and ⋮
		val bar = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setBackgroundColor(p.bg2) }
		tabRow = LinearLayout(this)
		tabs.forEach { k ->
			tabRow.addView(TextView(this).apply {
				text = getString(tabName[k]!!); textSize = 15f; gravity = Gravity.CENTER; tag = k
				minHeight = dp(48); setPadding(dp(14), 0, dp(14), 0)
				setOnClickListener { clearSelection(); fKind = null; tab = k; styleTabs(); rebuild() }
			})
		}
		tabScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(tabRow) }
		searchBox = EditText(this).apply {
			hint = getString(R.string.search_hint); setSingleLine(); background = null; visibility = android.view.View.GONE
			setTextColor(p.fg); setHintTextColor(pale(p)); setPadding(dp(16), 0, 0, 0)
			onText { query = it; rebuild() }
		}
		bar.addView(tabScroll, lp(0, WRAP, 1f))
		bar.addView(searchBox, lp(0, WRAP, 1f))
		bar.addView(btn(this, p, "search", getString(R.string.cd_search)) { setSearch(searchBox.visibility != android.view.View.VISIBLE) })
		bar.addView(btn(this, p, "more", getString(R.string.cd_more)) { mainMenu(it) })
		styleTabs()

		filterBar = TextView(this).apply {
			textSize = 14f; setTextColor(p.accent); setBackgroundColor(p.bg2); setPadding(dp(16), dp(8), dp(16), dp(8))
			visibility = android.view.View.GONE
			setOnClickListener { clearSelection(); fKind = null; rebuild(); styleTabs() }
			compoundDrawablePadding = dp(8)
			setCompoundDrawablesRelativeWithIntrinsicBounds(PithIcon(context, "left", p.accent, 18), null, null, null)
			gravity = Gravity.CENTER_VERTICAL
		}

		list = ListView(this).apply {
			divider = null; dividerHeight = 0; isVerticalScrollBarEnabled = false; selector = pressedSelector(p)
		}
		empty = TextView(this).apply { gravity = Gravity.CENTER; setTextColor(pale(p)); textSize = 15f; setPadding(dp(32), 0, dp(32), 0) }
		val fast = FastBar(this, p, list, autoHide = true)
		list.setOnScrollListener(object : AbsListView.OnScrollListener {
			override fun onScrollStateChanged(v: AbsListView, state: Int) = fast.scrollState(state)
			override fun onScroll(v: AbsListView, first: Int, visible: Int, total: Int) = fast.invalidate()
		})
		listBox = FrameLayout(this).apply {
			addView(list, FrameLayout.LayoutParams(MATCH, MATCH))
			addView(fast, FrameLayout.LayoutParams(dp(24), MATCH, Gravity.RIGHT))
			addView(empty, FrameLayout.LayoutParams(MATCH, MATCH))
		}
		list.emptyView = empty

		adapter = RowAdapter(p, { items.size }) { r, i ->
			val m = items[i]
			val t = m.track
			r.bind(m.title, m.sub, m.art, if (t != null || m.playlist != null) "more" else null, t != null && Player.current?.id == t.id, t != null && t.id in selected)
			if (t != null) r.trailing.setOnClickListener { v -> Actions.trackMenu(this, v, t, items.mapNotNull { x -> x.track }, label()) }
			val pln = m.playlist
			if (pln != null) r.trailing.setOnClickListener { v -> playlistMenu(v, pln) }
		}
		list.adapter = adapter
		list.setOnItemClickListener { _, _, pos, _ ->
			val m = items[pos]
			val t = m.track
			when {
				selected.isNotEmpty() -> if (t != null) toggleSelected(t)
				t != null -> Player.playList(items.mapNotNull { it.track }, pos, label())
				else -> m.click()
			}
		}
		list.setOnItemLongClickListener { _, _, pos, _ ->
			items[pos].track?.let { toggleSelected(it) }; true
		}

		mini = MiniPlayer(this, p) { startActivity(Intent(this, PlayerActivity::class.java)) }
		root.addView(bar, lp(MATCH, WRAP))
		root.addView(filterBar, lp(MATCH, WRAP))
		if (prefs.getString("ctrl_main", "bottom") == "top") root.addView(mini, lp(MATCH, WRAP))
		root.addView(listBox, lp(MATCH, 0, 1f))
		if (prefs.getString("ctrl_main", "bottom") != "top") root.addView(mini, lp(MATCH, WRAP))
		val frame = FrameLayout(this).apply { setBackgroundColor(p.bg); addView(root, FrameLayout.LayoutParams(MATCH, MATCH)) }
		selMenu = FloatingSelMenu(this, frame, p)
		buildSelectionMenu()
		// keep the button above the mini player when that sits at the bottom
		listBox.addOnLayoutChangeListener { v, _, _, _, bottom, _, _, _, _ ->
			val gap = (v.parent as View).height - bottom
			v.post { selMenu.setInsets(0, 0, gap) }
		}
		setContentView(frame)
	}

	//  selection //
	private fun buildSelectionMenu() = with(selMenu) {
		item(R.string.sel_all, reopen = true) { items.forEach { m -> m.track?.let { selected.add(it.id) } }; selectionChanged() }
		item(R.string.sel_reverse, reopen = true) {
			items.forEach { m -> m.track?.let { if (!selected.remove(it.id)) selected.add(it.id) } }
			selectionChanged()
		}
		separator()
		item(R.string.m_play) { withSelection { Player.playList(it, 0, label()) } }
		item(R.string.m_shuffle) { withSelection { Player.playList(it, it.indices.random(), label(), true) } }
		item(R.string.m_play_next) { withSelection { Actions.playNext(this@MainActivity, it, label()) } }
		item(R.string.m_add_queue) { withSelection { Actions.addToQueue(this@MainActivity, it, label()) } }
		item(R.string.m_add_playlist) { withSelection { Actions.addToPlaylist(this@MainActivity, it) } }
		separator()
		item(R.string.m_share) { withSelection { Actions.share(this@MainActivity, it) } }
		item(R.string.m_delete) { deleteTracks(selectedTracks()) }
	}

	private fun selectedTracks() = items.mapNotNull { it.track }.filter { it.id in selected }

	private fun withSelection(act: (List<Track>) -> Unit) {
		val ts = selectedTracks()
		clearSelection()
		if (ts.isNotEmpty()) act(ts)
	}

	private fun toggleSelected(t: Track) {
		if (!selected.remove(t.id)) selected.add(t.id)
		selectionChanged()
	}

	private fun clearSelection() {
		if (selected.isEmpty()) return
		selected.clear(); selectionChanged()
	}

	private fun selectionChanged() {
		selMenu.update(selected.size, getString(R.string.cd_selection, selected.size))
		list.invalidateViews()
	}

	private fun styleTabs() {
		for (i in 0 until tabRow.childCount) (tabRow.getChildAt(i) as TextView).apply {
			val sel = fKind == null && tag == tab
			setTextColor(if (sel) p.accent else pale(p)); setTypeface(null, if (sel) Typeface.BOLD else Typeface.NORMAL)
		}
	}

	private fun setSearch(on: Boolean) {
		val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
		tabScroll.visibility = if (on) android.view.View.GONE else android.view.View.VISIBLE
		searchBox.visibility = if (on) android.view.View.VISIBLE else android.view.View.GONE
		if (on) { searchBox.requestFocus(); imm.showSoftInput(searchBox, 0) }
		else { searchBox.setText(""); imm.hideSoftInputFromWindow(searchBox.windowToken, 0) }
	}

	private fun mainMenu(anchor: android.view.View) {
		val m = PopupMenu(this, anchor)
		val onPlaylists = tab == "playlists" && (fKind == null || fKind == "playlist")
		listOfNotNull(R.string.m_sort, R.string.m_search, R.string.m_reload, R.string.m_import_playlist.takeIf { onPlaylists },
			R.string.m_settings, R.string.m_help, R.string.m_about)
			.forEach { m.menu.add(0, it, 0, it) }
		m.setOnMenuItemClickListener {
			when (it.itemId) {
				R.string.m_sort -> sortDialog()
				R.string.m_search -> setSearch(true)
				R.string.m_reload -> load()
				R.string.m_import_playlist -> pickM3u()
				R.string.m_settings -> startActivity(Intent(this, MusicSettings::class.java))
				R.string.m_help -> dialog(R.string.m_help, getString(R.string.help_text))
				R.string.m_about -> AboutDialog.show(this, R.string.about_text, R.string.about_license, SOURCE_URL, DONATE_URL)
			}
			true
		}
		m.show()
	}

	private fun dialog(title: Int, msg: String) =
		AlertDialog.Builder(this).setTitle(title).setMessage(msg).setPositiveButton(android.R.string.ok, null).show()

	// m3u import / export (SAF) //
	private fun playlistMenu(anchor: View, name: String) {
		val m = PopupMenu(this, anchor)
		m.menu.add(0, R.string.m_export_m3u, 0, R.string.m_export_m3u)
		m.setOnMenuItemClickListener { exportM3u(name); true }
		m.show()
	}

	private fun pickM3u() = openPicker(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
		.setType("*/*").putExtra(Intent.EXTRA_MIME_TYPES, M3u.OPEN_TYPES), REQ_IMPORT)

	private fun exportM3u(name: String) {
		exportName = name
		openPicker(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
			.setType(M3u.MIME).putExtra(Intent.EXTRA_TITLE, M3u.fileName(name)), REQ_EXPORT)
	}

	private fun openPicker(i: Intent, request: Int) {
		try { @Suppress("DEPRECATION") startActivityForResult(i, request) }
		catch (e: ActivityNotFoundException) { toast(R.string.no_file_picker) }
	}

	@Deprecated("Deprecated in Java")
	override fun onActivityResult(rc: Int, result: Int, data: Intent?) {
		@Suppress("DEPRECATION") super.onActivityResult(rc, result, data)
		val uri = data?.data
		if (result != RESULT_OK || uri == null) return
		when (rc) {
			REQ_IMPORT -> importFrom(uri)
			REQ_EXPORT -> exportTo(uri)
		}
	}

	private fun importFrom(uri: Uri) {
		val app = applicationContext
		val fallback = getString(R.string.imported_playlist)
		Library.background {
			val r = try { M3u.read(app, uri, Library.tracks, fallback) } catch (e: Exception) { null }
			runOnUiThread {
				when {
					r == null -> toast(R.string.import_failed)
					r.ids.isEmpty() -> toast(R.string.import_no_match)
					else -> {
						val name = Playlists.create(prefs, r.name, r.ids)
						toast(R.string.import_done, name, r.ids.size, r.total)
						rebuild()
					}
				}
			}
		}
	}

	private fun exportTo(uri: Uri) {
		val name = exportName ?: return
		exportName = null
		val app = applicationContext
		Library.background {
			val ok = try { M3u.write(app, uri, Playlists.tracks(prefs, name)); true } catch (e: Exception) { false }
			runOnUiThread { toast(if (ok) R.string.export_done else R.string.export_failed) }
		}
	}

	// swipe between tabs //
	override fun dispatchTouchEvent(e: MotionEvent): Boolean {
		when (e.actionMasked) {
			MotionEvent.ACTION_DOWN -> {
				downX = e.rawX; downY = e.rawY; swiping = false
				tracking = fKind == null && tabs.size > 1 && inside(listBox, e)
			}
			MotionEvent.ACTION_POINTER_DOWN -> tracking = false
			MotionEvent.ACTION_MOVE -> {
				if (swiping) return true
				if (tracking) {
					val dx = abs(e.rawX - downX); val dy = abs(e.rawY - downY)
					val slop = ViewConfiguration.get(this).scaledTouchSlop
					if (dy > slop && dy >= dx) tracking = false // vertical: leave it to the list
					else if (dx > slop * 2 && dx > dy * 2) {
						swiping = true
						// cancel the list press
						val c = MotionEvent.obtain(e); c.action = MotionEvent.ACTION_CANCEL
						super.dispatchTouchEvent(c); c.recycle()
						return true
					}
				}
			}
			MotionEvent.ACTION_UP -> if (swiping) {
				swiping = false
				val dx = e.rawX - downX
				if (abs(dx) >= dp(64)) stepTab(if (dx < 0) 1 else -1)
				return true
			}
			MotionEvent.ACTION_CANCEL -> swiping = false
		}
		return super.dispatchTouchEvent(e)
	}

	private fun inside(v: View, e: MotionEvent): Boolean {
		val loc = IntArray(2); v.getLocationOnScreen(loc)
		return e.rawX >= loc[0] && e.rawX < loc[0] + v.width && e.rawY >= loc[1] && e.rawY < loc[1] + v.height
	}

	private fun stepTab(step: Int) {
		val i = tabs.indexOf(tab) + step
		if (i !in tabs.indices) return
		clearSelection()
		tab = tabs[i]
		styleTabs(); rebuild(); list.setSelection(0)
		tabRow.getChildAt(i)?.let { tabScroll.smoothScrollTo(it.left - (tabScroll.width - it.width) / 2, 0) }
	}

	//  sorting //
	private val sortKeys = listOf("title", "artist", "album", "added", "duration")
	private val sortNames = listOf(R.string.sort_title, R.string.sort_artist, R.string.sort_album, R.string.sort_added, R.string.sort_duration)

	private fun sortDialog() {
		val cur = prefs.getString("sort", "title"); val desc = prefs.getBoolean("sort_desc", false)
		val labels = sortKeys.mapIndexed { i, k -> getString(sortNames[i]) + if (k == cur) (if (desc) " ↓" else " ↑") else "" }.toTypedArray()
		AlertDialog.Builder(this).setTitle(R.string.m_sort).setSingleChoiceItems(labels, sortKeys.indexOf(cur)) { d, w ->
			val e = prefs.edit()
			if (sortKeys[w] == cur) e.putBoolean("sort_desc", !desc) else e.putString("sort", sortKeys[w]).putBoolean("sort_desc", false)
			e.apply(); d.dismiss(); rebuild()
		}.show()
	}

	private fun key(s: String): String {
		if (!prefs.getBoolean("ignore_numbers", false)) return s.lowercase()
		return s.replace(Regex("^[\\d\\W_]+"), "").ifEmpty { s }.lowercase()
	}

	private fun sorted(l: List<Track>): List<Track> {
		val c: Comparator<Track> = when (prefs.getString("sort", "title")) {
			"artist" -> compareBy<Track>({ key(it.artist) }, { key(it.title) })
			"album" -> compareBy<Track>({ key(it.album) }, { it.no })
			"added" -> compareBy<Track> { it.added }
			"duration" -> compareBy<Track> { it.duration }
			else -> compareBy<Track> { key(it.title) }
		}
		val r = l.sortedWith(c) // Comparator.reversed() is API 24+, so reverse the list instead
		return if (prefs.getBoolean("sort_desc", false)) r.reversed() else r
	}

	// data //
	private val audioPerm get() = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
	private fun granted(perm: String) = Build.VERSION.SDK_INT < 23 || checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED

	private fun ensurePerm() {
		val need = ArrayList<String>()
		if (!granted(audioPerm)) need.add(audioPerm)
		if (Build.VERSION.SDK_INT >= 33 && !granted(Manifest.permission.POST_NOTIFICATIONS)) need.add(Manifest.permission.POST_NOTIFICATIONS)
		if (granted(audioPerm)) load()
		if (need.isNotEmpty()) requestPermissions(need.toTypedArray(), REQ_PERM)
	}

	override fun onRequestPermissionsResult(rc: Int, perms: Array<out String>, res: IntArray) {
		super.onRequestPermissionsResult(rc, perms, res)
		if (rc != REQ_PERM || !perms.contains(audioPerm)) return
		if (granted(audioPerm)) load() else { loading = false; rebuild(); toast(R.string.perm_needed) }
	}

	private fun load() { loading = true; rebuild(); Library.load(this) { loading = false; rebuild() } }

	private fun setFilter(kind: String, v: String) { clearSelection(); fKind = kind; fVal = v; styleTabs(); rebuild(); list.setSelection(0) }

	private fun filterName(): String = when (fKind) {
		"album" -> Library.tracks.firstOrNull { it.albumId.toString() == fVal }?.album ?: ""
		else -> fVal
	}
	private fun label() = if (fKind != null) filterName() else getString(tabName[tab]!!)

	private fun trackItems(ts: List<Track>) = ts.map { t -> Item(t.title, t.artist, t, t, "${t.title} ${t.artist} ${t.album}") }

	private fun rebuild() {
		val lib = Library.tracks
		val ts: List<Track>? = when (fKind) {
			"artist" -> sorted(lib.filter { it.artist == fVal })
			"album" -> lib.filter { it.albumId.toString() == fVal }.sortedBy { it.no }
			"playlist" -> Playlists.tracks(prefs, fVal)
			else -> null
		}
		val base: List<Item> = when {
			ts != null -> trackItems(ts)
			tab == "albums" -> lib.groupBy { it.albumId }.values.map { g ->
				Item(g[0].album, g[0].artist, g[0], null, "${g[0].album} ${g[0].artist}") { setFilter("album", g[0].albumId.toString()) }
			}.sortedBy { key(it.title) }
			tab == "artists" -> lib.groupBy { it.artist }.map { (a, g) ->
				Item(a, getString(R.string.n_tracks, g.size), g[0], null, a) { setFilter("artist", a) }
			}.sortedBy { key(it.title) }
			tab == "playlists" -> Playlists.all(prefs).map { (n, ids) ->
				Item(n, getString(R.string.n_tracks, ids.size), ids.firstNotNullOfOrNull { Library.byId(it) }, null, n, playlist = n) { setFilter("playlist", n) }
			}
			else -> trackItems(sorted(lib))
		}
		val tokens = query.lowercase().split(" ").filter { it.isNotEmpty() }
		val shown = if (tokens.isEmpty()) base else base.filter { m -> tokens.all { m.hay.lowercase().contains(it) } }

		items = if (fKind == null && tab == "playlists" && !loading) shown + Item(getString(R.string.import_m3u_entry),
			getString(if (base.isEmpty()) R.string.empty_playlists else R.string.import_m3u_sub), null, null, "") { pickM3u() } else shown
		filterBar.visibility = if (fKind != null) android.view.View.VISIBLE else android.view.View.GONE
		filterBar.text = filterName()
		empty.setText(when { loading -> R.string.loading; else -> R.string.empty_library })
		// never act on rows that are no longer listed
		if (selected.retainAll(items.mapNotNull { it.track?.id }.toSet())) selectionChanged()
		adapter.notifyDataSetChanged()
	}

	override fun onBack(): Boolean = when {
		selMenu.dismiss() -> true
		selected.isNotEmpty() -> { clearSelection(); true }
		searchBox.visibility == android.view.View.VISIBLE -> { setSearch(false); true }
		fKind != null -> { clearSelection(); fKind = null; styleTabs(); rebuild(); true }
		else -> false
	}

	private companion object { const val REQ_IMPORT = 0x6101; const val REQ_EXPORT = 0x6102 }
}
