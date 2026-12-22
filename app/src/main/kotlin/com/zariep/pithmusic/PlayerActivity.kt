package com.zariep.pithmusic

import android.app.AlertDialog
import android.content.res.ColorStateList
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.*
import com.zariep.pithlib.theme.icon
import kotlin.math.abs
import kotlin.math.min

class PlayerActivity : PithActivity() {
	private val h = Handler(Looper.getMainLooper())
	private lateinit var root: FrameLayout
	private lateinit var queuePanel: QueuePanel
	private lateinit var art: ImageView
	private lateinit var tTitle: TextView
	private lateinit var tArtist: TextView
	private lateinit var tAlbum: TextView
	private lateinit var headTitle: TextView
	private lateinit var headSub: TextView
	private lateinit var seek: SeekBar
	private lateinit var tPos: TextView
	private lateinit var tDur: TextView
	private lateinit var bPlay: ImageView
	private lateinit var bRepeat: ImageView
	private lateinit var bShuffle: ImageView
	private lateinit var handle: LinearLayout
	private lateinit var handleText: TextView
	private var queueOpen = false
	private var dragging = false
	private var cancelSeek = false

	private val pl: () -> Unit = { refresh() }
	private val tick = object : Runnable {
		override fun run() {
			if (!dragging) { seek.progress = Player.position; tPos.text = fmt(Player.position) }
			h.postDelayed(this, 500)
		}
	}

	override fun layoutSig() = prefs.getString("ctrl_player", "bottom") + prefs.getString("ctrl_main", "bottom")

	override fun onCreate(b: Bundle?) {
		super.onCreate(b)
		root = FrameLayout(this).apply { setBackgroundColor(p.bg) }
		val page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

		// title bar
		val bar = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setBackgroundColor(p.bg2) }
		bar.addView(btn(this, p, "back", getString(R.string.cd_back)) { finish() })
		headTitle = TextView(this).apply { textSize = 16f; setTextColor(p.fg); setSingleLine(); ellipsize = TextUtils.TruncateAt.END }
		headSub = TextView(this).apply { textSize = 12f; setTextColor(pale(p)); setSingleLine(); ellipsize = TextUtils.TruncateAt.END }
		bar.addView(LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; addView(headTitle); addView(headSub) }, lp(0, WRAP, 1f))
		bar.addView(btn(this, p, "more", getString(R.string.cd_more)) { v ->
			Player.current?.let { Actions.trackMenu(this, v, it, Player.queue, Player.label) }
		})

		// cover + texts
		art = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP; setBackgroundColor(p.bg2) }
		tTitle = TextView(this).apply { textSize = 24f; setTextColor(p.fg); typeface = android.graphics.Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER; maxLines = 2; ellipsize = TextUtils.TruncateAt.END }
		tArtist = TextView(this).apply { textSize = 17f; setTextColor(pale(p)); gravity = Gravity.CENTER; setSingleLine(); ellipsize = TextUtils.TruncateAt.END }
		tAlbum = TextView(this).apply { textSize = 14f; setTextColor(pale(p)); gravity = Gravity.CENTER; setSingleLine(); ellipsize = TextUtils.TruncateAt.END }
		val content = LinearLayout(this).apply {
			orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(dp(24), dp(16), dp(24), dp(8))
			addView(art, lp(dp(200), dp(200)).apply { bottomMargin = dp(16) })
			addView(tTitle, lp(MATCH, WRAP)); addView(tArtist, lp(MATCH, WRAP).apply { topMargin = dp(4) }); addView(tAlbum, lp(MATCH, WRAP).apply { topMargin = dp(2) })
		}
		val scroll = ScrollView(this).apply { isFillViewport = true; addView(content, FrameLayout.LayoutParams(MATCH, MATCH)) }
		scroll.addOnLayoutChangeListener { _, l, t, r, bt, _, _, _, _ ->
			val s = min(r - l - dp(48), ((bt - t) * 0.55f).toInt()).coerceAtLeast(dp(120))
			if (art.layoutParams.width != s) art.layoutParams = lp(s, s).apply { bottomMargin = dp(16) }
		}

		val controls = buildControls()
		handleText = TextView(this).apply { textSize = 14f; setTextColor(p.fg); setPadding(dp(8), 0, 0, 0) }
		handle = LinearLayout(this).apply {
			gravity = Gravity.CENTER; setBackgroundColor(p.bg2); minimumHeight = dp(48)
			addView(ImageView(context).apply { icon("up", p.fg, 20) }); addView(handleText)
		}
		handle.onSwipe(true, tap = { setQueue(true) }) { setQueue(true) }

		val top = prefs.getString("ctrl_player", "bottom") == "top"
		page.addView(bar, lp(MATCH, WRAP))
		if (top) page.addView(controls, lp(MATCH, WRAP))
		page.addView(scroll, lp(MATCH, 0, 1f))
		if (!top) page.addView(controls, lp(MATCH, WRAP))
		page.addView(handle, lp(MATCH, WRAP))
		root.addView(page, FrameLayout.LayoutParams(MATCH, MATCH))

		queuePanel = QueuePanel(this) { setQueue(false) }.apply { visibility = View.INVISIBLE }
		root.addView(queuePanel, FrameLayout.LayoutParams(MATCH, MATCH))
		root.post { queuePanel.translationY = root.height.toFloat(); queuePanel.visibility = View.VISIBLE }
		setContentView(root)
	}

	private fun buildControls(): LinearLayout {
		val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(8), dp(16), dp(8)); setBackgroundColor(p.bg) }

		tPos = TextView(this).apply { textSize = 13f; setTextColor(p.fg); setPadding(dp(4), dp(8), dp(8), dp(8)); setOnClickListener { jump() } }
		tDur = TextView(this).apply { textSize = 13f; setTextColor(p.fg); setPadding(dp(8), dp(8), dp(4), dp(8)); setOnClickListener { jump() } }
		seek = SeekBar(this).apply {
			progressTintList = ColorStateList.valueOf(p.accent); thumbTintList = ColorStateList.valueOf(p.accent)
			progressBackgroundTintList = ColorStateList.valueOf(fade(p.fg, 0x44))
			setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
				override fun onProgressChanged(s: SeekBar, v: Int, user: Boolean) { if (user) tPos.text = fmt(v) }
				override fun onStartTrackingTouch(s: SeekBar) { dragging = true }
				override fun onStopTrackingTouch(s: SeekBar) {
					dragging = false
					if (!cancelSeek) Player.seekTo(s.progress)
					cancelSeek = false
				}
			})
		}


		val slop = ViewConfiguration.get(this).scaledTouchSlop
		var x0 = 0f
		val lpress = Runnable { cancelSeek = true; seek.progress = Player.position; jump() }
		seek.setOnTouchListener { _, e ->
			when (e.actionMasked) {
				MotionEvent.ACTION_DOWN -> { x0 = e.x; h.postDelayed(lpress, ViewConfiguration.getLongPressTimeout().toLong()) }
				MotionEvent.ACTION_MOVE -> if (abs(e.x - x0) > slop) h.removeCallbacks(lpress)
				else -> h.removeCallbacks(lpress)
			}
			false
		}
		val seekRow = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; addView(tPos); addView(seek, lp(0, WRAP, 1f)); addView(tDur) }

		bRepeat = btn(this, p, "repeat", getString(R.string.cd_repeat)) { Player.toggleRepeat() }
		bPlay = btn(this, p, "play", getString(R.string.cd_play), 36) { Player.toggle() }
		bShuffle = btn(this, p, "shuffle", getString(R.string.cd_shuffle)) { Player.toggleShuffle() }
		val row = LinearLayout(this).apply {
			gravity = Gravity.CENTER_VERTICAL
			val w = { v: View -> addView(v, lp(0, dp(56), 1f)) }
			w(bRepeat)
			w(btn(this@PlayerActivity, p, "prev", getString(R.string.cd_prev)) { Player.prev() })
			w(bPlay)
			w(btn(this@PlayerActivity, p, "next", getString(R.string.cd_next)) { Player.next() })
			w(bShuffle)
		}
		box.addView(seekRow, lp(MATCH, WRAP)); box.addView(row, lp(MATCH, WRAP))
		return box
	}

	// timestamp popup
	private fun jump() {
		val t = Player.current ?: return
		val total = t.duration / 1000; val cur = Player.position / 1000
		val mp = NumberPicker(this).apply { minValue = 0; maxValue = total / 60; value = cur / 60; wrapSelectorWheel = false }
		val sp = NumberPicker(this).apply { minValue = 0; maxValue = 59; value = cur % 60; setFormatter { "%02d".format(it) } }
		val colon = TextView(this).apply { text = ":"; textSize = 24f; setPadding(dp(8), 0, dp(8), 0) }
		val row = LinearLayout(this).apply { gravity = Gravity.CENTER; setPadding(0, dp(16), 0, dp(8)); addView(mp); addView(colon); addView(sp) }
		AlertDialog.Builder(this).setTitle(R.string.jump_to).setView(row)
			.setPositiveButton(android.R.string.ok) { _, _ -> Player.seekTo((mp.value * 60 + sp.value).coerceAtMost(total) * 1000) }
			.setNegativeButton(android.R.string.cancel, null).show()
	}

	private fun refresh() {
		val t = Player.current
		if (t == null) { finish(); return }
		headTitle.text = t.title; headSub.text = Player.label.ifEmpty { t.artist }
		tTitle.text = t.title; tArtist.text = t.artist; tAlbum.text = t.album
		Art.load(this, t, 600, art)
		seek.max = t.duration; tDur.text = fmt(t.duration)
		if (!dragging) { seek.progress = Player.position; tPos.text = fmt(Player.position) }
		bPlay.icon(if (Player.playing) "pause" else "play", p.fg, 36)
		bRepeat.icon(if (Player.repeat == 2) "repeat_one" else "repeat", if (Player.repeat == 0) pale(p) else p.accent)
		bShuffle.icon("shuffle", if (Player.shuffle) p.accent else pale(p))
		handleText.text = "${getString(R.string.queue)} · ${Player.queue.size}"
	}

	private fun setQueue(open: Boolean) {
		queueOpen = open
		queuePanel.animate().translationY(if (open) 0f else root.height.toFloat()).setDuration(220).start()
		if (open) queuePanel.scrollToCurrent()
	}

	override fun onStart() { super.onStart(); Player.listen(pl); refresh(); h.post(tick) }
	override fun onStop() { super.onStop(); Player.unlisten(pl); h.removeCallbacks(tick) }

	override fun onBack(): Boolean { if (queueOpen) { setQueue(false); return true }; return false }
}
