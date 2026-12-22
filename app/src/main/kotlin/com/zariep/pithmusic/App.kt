package com.zariep.pithmusic

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import com.zariep.pithlib.theme.PithTheme

class App : Application() {
	override fun onCreate() { super.onCreate(); registerMusicIcons(); Player.init(this) }
}

object Store {
	fun prefs(c: Context): SharedPreferences =
		c.applicationContext.getSharedPreferences("pith_music", Context.MODE_PRIVATE)
}
