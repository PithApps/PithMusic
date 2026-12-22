package com.zariep.pithmusic

import android.app.*
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.IBinder

class MusicService : Service() {
	private lateinit var session: MediaSession
	private lateinit var nm: NotificationManager
	private val l: () -> Unit = { update() }
	private val noisy = object : BroadcastReceiver() {
		override fun onReceive(c: Context, i: Intent) { if (Player.playing) Player.pause() }
	}

	override fun onBind(i: Intent?): IBinder? = null

	override fun onCreate() {
		super.onCreate()
		Player.serviceUp = true
		nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
		if (Build.VERSION.SDK_INT >= 26)
			nm.createNotificationChannel(NotificationChannel(CH, getString(R.string.channel), NotificationManager.IMPORTANCE_LOW))
		session = MediaSession(this, "PithMusic").apply {
			setCallback(object : MediaSession.Callback() {
				override fun onPlay() = Player.resume()
				override fun onPause() = Player.pause()
				override fun onSkipToNext() = Player.next()
				override fun onSkipToPrevious() = Player.prev()
				override fun onSeekTo(pos: Long) = Player.seekTo(pos.toInt())
			})
			isActive = true
		}
		val f = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
		if (Build.VERSION.SDK_INT >= 33) registerReceiver(noisy, f, Context.RECEIVER_NOT_EXPORTED) else registerReceiver(noisy, f)
		fg(build())
		Player.listen(l)
	}

	override fun onStartCommand(i: Intent?, flags: Int, startId: Int): Int {
		when (i?.action) { A_PREV -> Player.prev(); A_TOGGLE -> Player.toggle(); A_NEXT -> Player.next() }
		return START_NOT_STICKY
	}

	override fun onDestroy() {
		Player.unlisten(l); Player.serviceUp = false
		try { unregisterReceiver(noisy) } catch (e: Exception) { }
		session.release(); nm.cancel(ID)
		super.onDestroy()
	}

	private fun fg(n: Notification) {
		if (Build.VERSION.SDK_INT >= 29) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
		else startForeground(ID, n)
	}

	private fun update() {
		val t = Player.current
		if (t == null) { stopSelf(); return }
		Art.ensure(this, t, 256) { update() }
		session.setPlaybackState(PlaybackState.Builder()
			.setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or
					PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS or PlaybackState.ACTION_SEEK_TO)
			.setState(if (Player.playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED, Player.position.toLong(), 1f)
			.build())
		session.setMetadata(MediaMetadata.Builder()
			.putString(MediaMetadata.METADATA_KEY_TITLE, t.title).putString(MediaMetadata.METADATA_KEY_ARTIST, t.artist)
			.putString(MediaMetadata.METADATA_KEY_ALBUM, t.album).putLong(MediaMetadata.METADATA_KEY_DURATION, t.duration.toLong())
			.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, Art.cached(t, 256)).build())
		val n = build()
		if (Player.playing) fg(n) else {
			if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_DETACH) else stopForeground(false)
			nm.notify(ID, n)
		}
	}

	@Suppress("DEPRECATION")
	private fun act(icon: Int, title: String, a: String) = Notification.Action.Builder(
		icon, title,
		PendingIntent.getService(this, a.hashCode(), Intent(this, MusicService::class.java).setAction(a),
			PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)).build()

	private fun build(): Notification {
		val t = Player.current
		val open = PendingIntent.getActivity(this, 0, Intent(this, PlayerActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
		val nb = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CH)
		else @Suppress("DEPRECATION") Notification.Builder(this).setPriority(Notification.PRIORITY_LOW)
		return nb
			.setSmallIcon(android.R.drawable.ic_media_play)
			.setContentTitle(t?.title ?: getString(R.string.app_name)).setContentText(t?.artist)
			.setLargeIcon(t?.let { Art.cached(it, 256) })
			.setContentIntent(open).setOnlyAlertOnce(true).setShowWhen(false)
			.addAction(act(android.R.drawable.ic_media_previous, getString(R.string.cd_prev), A_PREV))
			.addAction(act(if (Player.playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
				getString(R.string.cd_play), A_TOGGLE))
			.addAction(act(android.R.drawable.ic_media_next, getString(R.string.cd_next), A_NEXT))
			.setStyle(Notification.MediaStyle().setMediaSession(session.sessionToken).setShowActionsInCompactView(0, 1, 2))
			.build()
	}

	companion object {
		const val CH = "playback"; const val ID = 1
		const val A_PREV = "pith.prev"; const val A_TOGGLE = "pith.toggle"; const val A_NEXT = "pith.next"
	}
}
