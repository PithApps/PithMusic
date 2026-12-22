package com.zariep.pithmusic

import android.content.ContentUris
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.StateListDrawable
import android.graphics.drawable.RippleDrawable
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.util.LruCache
import android.util.Size
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import com.zariep.pithlib.theme.Palette
import com.zariep.pithlib.theme.icon
import java.util.concurrent.Executors
import kotlin.math.abs

const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density + .5f).toInt()
fun lp(w: Int, h: Int, weight: Float = 0f) = LinearLayout.LayoutParams(w, h, weight)
fun fade(c: Int, a: Int) = (c and 0x00FFFFFF) or (a shl 24)
fun mix(a: Int, b: Int, t: Float): Int = Color.rgb(
	(Color.red(a) * (1 - t) + Color.red(b) * t).toInt(),
	(Color.green(a) * (1 - t) + Color.green(b) * t).toInt(),
	(Color.blue(a) * (1 - t) + Color.blue(b) * t).toInt())
fun pale(p: Palette) = mix(p.fg, p.bg, .45f)
fun fmt(ms: Int): String { val s = ms / 1000; return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60) }

fun EditText.onText(f: (String) -> Unit) = addTextChangedListener(object : TextWatcher {
	override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
	override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
	override fun afterTextChanged(s: Editable?) = f(s?.toString() ?: "")
})

fun btn(c: Context, p: Palette, id: String, desc: String, size: Int = 24, click: (View) -> Unit) = ImageView(c).apply {
	icon(id, p.fg, size); scaleType = ImageView.ScaleType.CENTER
	minimumWidth = c.dp(48); minimumHeight = c.dp(48); contentDescription = desc
	background = RippleDrawable(ColorStateList.valueOf(fade(p.fg, 0x33)), null, null)
	setOnClickListener(click)
}

fun View.onSwipe(up: Boolean, tap: (() -> Unit)? = null, act: () -> Unit) {
	var y0 = 0f
	if (tap != null) setOnClickListener { tap() }
	setOnTouchListener { v, e ->
		when (e.actionMasked) {
			MotionEvent.ACTION_DOWN -> y0 = e.rawY
			MotionEvent.ACTION_UP -> {
				val dy = e.rawY - y0
				if ((up && dy < -v.context.dp(40)) || (!up && dy > v.context.dp(40))) act()
				else if (abs(dy) < v.context.dp(10)) v.performClick()
			}
		}
		true
	}
}

// Album art
object Art {
	private val cache = object : LruCache<String, Bitmap>(16 shl 20) {
		override fun sizeOf(k: String, v: Bitmap) = v.byteCount
	}
	private val none = HashSet<String>()
	private val ex = Executors.newFixedThreadPool(2)
	private val h = Handler(Looper.getMainLooper())

	private fun key(t: Track, px: Int) = (if (t.albumId > 0) "a${t.albumId}" else "t${t.id}") + "@$px"
	fun cached(t: Track, px: Int): Bitmap? = cache.get(key(t, px))

	fun load(c: Context, t: Track, px: Int, iv: ImageView) {
		val k = key(t, px); iv.tag = k
		val b = cache.get(k)
		if (b != null) { iv.setImageBitmap(b); return }
		iv.setImageDrawable(null)
		if (k in none) return
		fetchAsync(c, t, px, k) { if (iv.tag == k) iv.setImageBitmap(it) }
	}

	fun ensure(c: Context, t: Track, px: Int, done: () -> Unit) {
		val k = key(t, px)
		if (cache.get(k) == null && k !in none) fetchAsync(c, t, px, k) { done() }
	}

	private fun fetchAsync(c: Context, t: Track, px: Int, k: String, done: (Bitmap?) -> Unit) {
		val app = c.applicationContext
		ex.execute {
			val b = fetch(app, t, px)
			h.post { if (b == null) none.add(k) else cache.put(k, b); done(b) }
		}
	}

	private fun fetch(c: Context, t: Track, px: Int): Bitmap? = try {
		if (Build.VERSION.SDK_INT >= 29) c.contentResolver.loadThumbnail(t.uri, Size(px, px), null)
		else c.contentResolver.openInputStream(ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), t.albumId))
			?.use { BitmapFactory.decodeStream(it) }?.let { Bitmap.createScaledBitmap(it, px, px, true) }
	} catch (e: Exception) { null }
}

class Row(c: Context, private val p: Palette) : LinearLayout(c) {
	val art = ImageView(c)
	val title = TextView(c)
	val sub = TextView(c)
	val trailing = ImageView(c)

	init {
		gravity = Gravity.CENTER_VERTICAL
		setPadding(c.dp(12), c.dp(4), 0, c.dp(4))
		art.scaleType = ImageView.ScaleType.CENTER_CROP
		art.setBackgroundColor(p.bg2)
		addView(art, lp(c.dp(48), c.dp(48)))
		title.apply { textSize = 16f; setTextColor(p.fg); setSingleLine(); ellipsize = TextUtils.TruncateAt.END }
		sub.apply { textSize = 13f; setTextColor(pale(p)); setSingleLine(); ellipsize = TextUtils.TruncateAt.END }
		val col = LinearLayout(c).apply { orientation = VERTICAL; setPadding(c.dp(12), 0, c.dp(4), 0); addView(title); addView(sub) }
		addView(col, lp(0, WRAP, 1f))
		trailing.apply { scaleType = ImageView.ScaleType.CENTER; isClickable = true
			background = RippleDrawable(ColorStateList.valueOf(fade(p.fg, 0x33)), null, null) }
		addView(trailing, lp(c.dp(48), c.dp(48)))
	}

	fun bind(t: String, s: String, track: Track?, trail: String?, on: Boolean, selected: Boolean = false) {
		title.text = t; sub.text = s
		title.setTextColor(if (on) p.accent else p.fg)
		if (track != null) Art.load(context, track, context.dp(48), art) else { art.tag = null; art.setImageDrawable(null) }
		trailing.visibility = if (trail == null) GONE else VISIBLE
		if (trail != null) trailing.icon(trail, p.fg)
		trailing.setOnClickListener(null); trailing.setOnTouchListener(null)

		setBackgroundColor(if (selected) fade(p.accent, 0x55) else if (on) fade(p.accent, 0x1F) else 0)
	}
}

class RowAdapter(private val p: Palette, private val count: () -> Int, private val bind: (Row, Int) -> Unit) : BaseAdapter() {
	override fun getCount() = count()
	override fun getItem(i: Int): Any = i
	override fun getItemId(i: Int) = i.toLong()
	override fun getView(i: Int, v: View?, parent: ViewGroup): View {
		val r = (v as? Row) ?: Row(parent.context, p)
		bind(r, i)
		return r
	}
}

// Compact player bar
class MiniPlayer(c: Context, private val p: Palette, open: () -> Unit) : LinearLayout(c) {
	private val art = ImageView(c)
	private val title = TextView(c)
	private val sub = TextView(c)
	private val play: ImageView

	init {
		gravity = Gravity.CENTER_VERTICAL
		setBackgroundColor(p.bg2); setPadding(c.dp(8), c.dp(4), 0, c.dp(4)); visibility = GONE
		art.scaleType = ImageView.ScaleType.CENTER_CROP; art.setBackgroundColor(p.bg)
		addView(art, lp(c.dp(44), c.dp(44)))
		title.apply { textSize = 15f; setTextColor(p.fg); setSingleLine(); ellipsize = TextUtils.TruncateAt.END }
		sub.apply { textSize = 12f; setTextColor(pale(p)); setSingleLine(); ellipsize = TextUtils.TruncateAt.END }
		addView(LinearLayout(c).apply { orientation = VERTICAL; setPadding(c.dp(10), 0, c.dp(6), 0); addView(title); addView(sub) }, lp(0, WRAP, 1f))
		addView(btn(c, p, "prev", c.getString(R.string.cd_prev)) { Player.prev() })
		play = btn(c, p, "play", c.getString(R.string.cd_play), 28) { Player.toggle() }
		addView(play)
		addView(btn(c, p, "next", c.getString(R.string.cd_next)) { Player.next() })
		setOnClickListener { open() }
	}

	fun refresh() {
		val t = Player.current
		visibility = if (t == null) GONE else VISIBLE
		if (t != null) { title.text = t.title; sub.text = t.artist; Art.load(context, t, context.dp(44), art) }
		play.icon(if (Player.playing) "pause" else "play", p.fg, 28)
	}
}

// List selector that only shows while a row is pressed
fun pressedSelector(p: Palette) = StateListDrawable().apply {
	addState(intArrayOf(android.R.attr.state_pressed), ColorDrawable(fade(p.fg, 0x22)))
	addState(intArrayOf(), ColorDrawable(0))
}

// Fast scroll thumb in its own narrow column (fix row button can't be clickable on Android 15+)
// autoHide: overlays the list, shows only while scrolling, and takes touches only on the visible thumb
class FastBar(c: Context, private val p: Palette, private val list: ListView, private val autoHide: Boolean = false) : View(c) {
	private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
	private val box = RectF()
	private val thumb = c.dp(48).toFloat()
	private val range get() = list.count - list.childCount
	private val thumbTop get() = (list.firstVisiblePosition.toFloat() / range).coerceIn(0f, 1f) * (height - thumb)
	private var dragging = false
	private val hide = Runnable { animate().alpha(0f).setDuration(300) }

	init { if (autoHide) alpha = 0f }

	// forward the list's scroll state here
	fun scrollState(state: Int) {
		if (!autoHide) return
		if (state == AbsListView.OnScrollListener.SCROLL_STATE_IDLE) hideLater() else show()
	}

	private fun show() {
		removeCallbacks(hide)
		animate().cancel()
		alpha = 1f
	}

	private fun hideLater() {
		removeCallbacks(hide)
		if (!dragging) postDelayed(hide, 1200)
	}

	override fun onDraw(canvas: Canvas) {
		if (range <= 0 || list.childCount == 0) return
		val y = thumbTop
		val w = context.dp(6).toFloat()
		box.set((width - w) / 2, y, (width + w) / 2, y + thumb)
		paint.color = fade(p.fg, 0x66)
		canvas.drawRoundRect(box, w / 2, w / 2, paint)
	}

	override fun onTouchEvent(e: MotionEvent): Boolean {
		when (e.actionMasked) {
			MotionEvent.ACTION_DOWN -> {
				if (range <= 0) return false
				// hidden, or outside the thumb: let the row and its button have the touch
				if (autoHide && (alpha == 0f || e.y < thumbTop || e.y > thumbTop + thumb)) return false
				dragging = true
				if (autoHide) show()
				parent.requestDisallowInterceptTouchEvent(true)
				list.smoothScrollBy(0, 0) // stop a running fling
				scrollTo(e.y)
			}
			MotionEvent.ACTION_MOVE -> scrollTo(e.y)
			MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
				dragging = false
				if (autoHide) hideLater()
			}
		}
		return true
	}

	private fun scrollTo(touchY: Float) {
		if (range <= 0) return
		val f = ((touchY - thumb / 2) / (height - thumb).coerceAtLeast(1f)).coerceIn(0f, 1f)
		list.setSelection((f * range + .5f).toInt())
		invalidate()
	}
}
