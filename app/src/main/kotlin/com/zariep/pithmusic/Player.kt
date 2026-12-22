package com.zariep.pithmusic

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.os.PowerManager

object Player {
	val queue = ArrayList<Track>()
	var index = -1; private set
	var label = ""
	var shuffle = false; private set
	var repeat = 0; private set // 0 off, 1 all, 2 one
	var playing = false; private set
	var serviceUp = false

	private lateinit var app: Context
	private var mp: MediaPlayer? = null
	private var resumeOnFocus = false
	private val listeners = ArrayList<() -> Unit>()
	private val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
		.setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
	private val focusListener = AudioManager.OnAudioFocusChangeListener { ch ->
		when (ch) {
			AudioManager.AUDIOFOCUS_LOSS -> { resumeOnFocus = false; if (playing) pause() }
			AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> if (playing) { resumeOnFocus = true; pause() }
			AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> mp?.setVolume(.2f, .2f)
			AudioManager.AUDIOFOCUS_GAIN -> {
				mp?.setVolume(1f, 1f)
				if (resumeOnFocus && !playing) { resumeOnFocus = false; resume() }
			}
		}
	}

	private val focusReq by lazy {
		AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(attrs)
			.setOnAudioFocusChangeListener(focusListener).build()
	}

	val current: Track? get() = queue.getOrNull(index)
	val position: Int get() = try { mp?.currentPosition ?: 0 } catch (e: Exception) { 0 }
	private val prefs get() = Store.prefs(app)

	fun init(c: Context) { app = c.applicationContext; reloadPrefs() }
	fun reloadPrefs() { shuffle = prefs.getBoolean("remember_shuffle", false) && prefs.getBoolean("shuffle", false) }

	fun listen(l: () -> Unit) { if (l !in listeners) listeners.add(l) }
	fun unlisten(l: () -> Unit) { listeners.remove(l) }
	private fun fire() { listeners.toList().forEach { it() } }

	// queue building
	fun playList(tracks: List<Track>, start: Int, lbl: String, forceShuffle: Boolean = false) {
		val src = ArrayList(tracks)
		if (src.isEmpty() || start !in src.indices) return
		if (forceShuffle) shuffle = true.also { saveShuffle(it) }
		queue.clear()
		if (shuffle) {
			queue.add(src[start]); queue.addAll(src.filterIndexed { i, _ -> i != start }.shuffled()); index = 0
		} else { queue.addAll(src); index = start }
		label = lbl
		play(index)
	}

	fun playNext(t: Track) { if (queue.isEmpty()) playList(listOf(t), 0, "") else { queue.add(index + 1, t); fire() } }
	fun addToQueue(t: Track) { if (queue.isEmpty()) playList(listOf(t), 0, "") else { queue.add(t); fire() } }

	fun move(from: Int, to: Int) {
		if (from == to || from !in queue.indices || to !in queue.indices) return
		queue.add(to, queue.removeAt(from))
		index = when {
			index == from -> to
			from < index && to >= index -> index - 1
			from > index && to <= index -> index + 1
			else -> index
		}
		fire()
	}

	fun removeTrack(id: Long) {
		val wasCur = current?.id == id
		val before = queue.subList(0, maxOf(index, 0)).count { it.id == id }
		queue.removeAll { it.id == id }
		index = (index - before).coerceAtMost(queue.size - 1)
		if (queue.isEmpty()) { releaseMp(); playing = false; index = -1; fire() }
		else if (wasCur) play(index) else fire()
	}

	// modes
	private fun saveShuffle(on: Boolean) { if (prefs.getBoolean("remember_shuffle", false)) prefs.edit().putBoolean("shuffle", on).apply() }
	fun toggleShuffle() {
		shuffle = !shuffle; saveShuffle(shuffle)
		if (shuffle && index + 1 < queue.size) queue.subList(index + 1, queue.size).shuffle()
		fire()
	}
	fun toggleRepeat() { repeat = (repeat + 1) % 3; fire() }

	// transport //
	fun play(i: Int) {
		if (i !in queue.indices) return
		index = i
		releaseMp()
		try {
			val m = MediaPlayer()
			m.setAudioAttributes(attrs)
			m.setWakeMode(app, PowerManager.PARTIAL_WAKE_LOCK)
			m.setDataSource(app, queue[i].uri)
			m.setOnCompletionListener { onComplete() }
			m.setOnErrorListener { _, _, _ -> playing = false; fire(); true }
			m.prepare()
			mp = m
			playing = requestFocus()
			if (playing) m.start()
		} catch (e: Exception) {
			mp = null; playing = false
			if (i < queue.size - 1) { play(i + 1); return }
		}
		ensureService()
		fire()
	}

	private fun onComplete() {
		when {
			repeat == 2 -> play(index)
			index < queue.size - 1 -> play(index + 1)
			repeat == 1 -> play(0)
			else -> { playing = false; try { mp?.seekTo(0) } catch (e: Exception) { }; fire() }
		}
	}

	fun toggle() { if (mp == null) { if (current != null) play(index) } else if (playing) pause() else resume() }
	fun pause() { try { mp?.pause() } catch (e: Exception) { }; playing = false; fire() }
	fun resume() {
		if (mp == null) { play(index); return }
		if (requestFocus()) { try { mp?.start(); playing = true } catch (e: Exception) { } }
		ensureService(); fire()
	}
	fun next() { if (index < queue.size - 1) play(index + 1) else if (repeat == 1 && queue.isNotEmpty()) play(0) }

	fun prev() { if (position > 2000 || index <= 0) seekTo(0) else play(index - 1) }
	fun seekTo(ms: Int) { try { mp?.seekTo(ms) } catch (e: Exception) { }; fire() }

	private fun requestFocus(): Boolean {
		val am = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
		val r = if (Build.VERSION.SDK_INT >= 26) am.requestAudioFocus(focusReq)
		else @Suppress("DEPRECATION") am.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
		return r == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
	}

	private fun releaseMp() { try { mp?.release() } catch (e: Exception) { }; mp = null }

	private fun ensureService() {
		if (playing && !serviceUp && !prefs.getBoolean("disable_notif", false)) {
			val i = Intent(app, MusicService::class.java)
			try { if (Build.VERSION.SDK_INT >= 26) app.startForegroundService(i) else app.startService(i) }
			catch (e: Exception) {}
		}
	}
}
