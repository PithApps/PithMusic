package com.zariep.pithmusic

import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import kotlin.math.abs

class QueuePanel(private val a: PithActivity, private val close: () -> Unit) : LinearLayout(a) {
	private val p = a.p
	private val list = ListView(a)
	private val mini = MiniPlayer(a, p) { close() }
	private val title = TextView(a)
	private val h = Handler(Looper.getMainLooper())
	private val slop = ViewConfiguration.get(a).scaledTouchSlop
	private var dragFrom = -1
	private var startY = 0f
	private var moved = false
	private var picked = false
	private var lastY = 0f
	private val pickRun = Runnable { pick() }

	// keeps scrolling while the finger rests near the top or bottom edge
	private val scrollRun = object : Runnable {
		override fun run() {
			if (dragFrom < 0) return
			val y = listY(lastY)
			val step = if (y < a.dp(48)) -a.dp(8) else if (y > list.height - a.dp(48)) a.dp(8) else 0
			if (step != 0) { list.scrollListBy(step); reorder() }
			h.postDelayed(this, 16)
		}
	}
	private val adapter: RowAdapter
	private val pl: () -> Unit = { refresh() }

	init {
		orientation = VERTICAL
		setBackgroundColor(p.bg)
		isClickable = true // swallow touches meant for the page underneath
		val bar = LinearLayout(a).apply { gravity = Gravity.CENTER_VERTICAL; setBackgroundColor(p.bg2) }
		bar.addView(btn(a, p, "down", a.getString(R.string.cd_close)) { close() })
		title.apply { textSize = 16f; setTextColor(p.fg) }
		bar.addView(title, lp(0, WRAP, 1f))
		bar.onSwipe(false) { close() }

		list.apply { divider = null; dividerHeight = 0; selector = pressedSelector(p) }
		adapter = RowAdapter(p, { Player.queue.size }) { r, i ->
			val t = Player.queue[i]
			r.bind(t.title, t.artist, t, "drag", i == Player.index)
			if (i == dragFrom && picked) r.setBackgroundColor(fade(p.accent, 0x44))
			r.trailing.tag = i
			r.trailing.contentDescription = a.getString(R.string.cd_reorder)
			r.trailing.setOnTouchListener { v, e -> handle(v, e) }
		}
		list.adapter = adapter
		list.setOnItemClickListener { _, _, i, _ -> Player.play(i) }
		list.setOnItemLongClickListener { _, v, i, _ -> Actions.trackMenu(a, v, Player.queue[i], Player.queue, Player.label); true }

		addView(bar, lp(MATCH, WRAP))
		val top = a.prefs.getString("ctrl_main", "bottom") == "top"
		if (top) addView(mini, lp(MATCH, WRAP))
		addView(list, lp(MATCH, 0, 1f))
		if (!top) addView(mini, lp(MATCH, WRAP))
	}

	override fun onAttachedToWindow() { super.onAttachedToWindow(); Player.listen(pl); refresh() }
	override fun onDetachedFromWindow() { endDrag(); Player.unlisten(pl); super.onDetachedFromWindow() }

	fun refresh() {
		title.text = "${a.getString(R.string.queue)} · ${Player.queue.size}"
		title.setPadding(0, 0, a.dp(8), 0)
		mini.refresh(); adapter.notifyDataSetChanged()
	}

	fun scrollToCurrent() = list.setSelection(maxOf(Player.index - 2, 0))

	private fun handle(v: View, e: MotionEvent): Boolean {
		if (e.actionMasked == MotionEvent.ACTION_DOWN) {
			dragFrom = v.tag as Int; startY = e.rawY; lastY = e.rawY; moved = false; picked = false
			v.parent.requestDisallowInterceptTouchEvent(true)
			h.postDelayed(pickRun, HOLD_MS)
		}
		return true
	}

	// Once a handle is down the panel follows the finger itself
	override fun dispatchTouchEvent(e: MotionEvent): Boolean {
		if (e.actionMasked == MotionEvent.ACTION_DOWN) endDrag()
		if (dragFrom < 0) return super.dispatchTouchEvent(e)
		when (e.actionMasked) {
			MotionEvent.ACTION_MOVE -> {
				lastY = e.rawY
				if (!moved && abs(lastY - startY) > slop) { moved = true; pick(); h.post(scrollRun) }
				if (moved) reorder()
			}
			MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
				if (e.actionMasked == MotionEvent.ACTION_UP && !moved) {
					if (picked) playNext(dragFrom) else if (dragFrom > 0) Player.move(dragFrom, dragFrom - 1)
				}
				endDrag()
				adapter.notifyDataSetChanged()
				// release the children, which never saw the end of this gesture
				val c = MotionEvent.obtain(e); c.action = MotionEvent.ACTION_CANCEL
				super.dispatchTouchEvent(c); c.recycle()
			}
		}
		return true
	}

	private fun pick() {
		if (picked || dragFrom < 0) return
		picked = true
		h.removeCallbacks(pickRun)
		performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
		adapter.notifyDataSetChanged()
	}

	private fun endDrag() {
		h.removeCallbacks(pickRun); h.removeCallbacks(scrollRun)
		dragFrom = -1; picked = false
	}

	private fun playNext(i: Int) {
		val cur = Player.index
		if (i == cur || i !in Player.queue.indices) return
		Player.move(i, if (i > cur) cur + 1 else cur)
		a.toast(R.string.will_play_next)
	}

	private fun listY(rawY: Float): Float {
		val loc = IntArray(2); list.getLocationOnScreen(loc)
		return rawY - loc[1]
	}

	private fun reorder() {
		val pos = list.pointToPosition(list.width / 2, listY(lastY).toInt())
		if (pos >= 0 && pos != dragFrom) {
			val from = dragFrom
			dragFrom = pos
			Player.move(from, pos)
		}
	}

	private companion object { const val HOLD_MS = 200L }
}
