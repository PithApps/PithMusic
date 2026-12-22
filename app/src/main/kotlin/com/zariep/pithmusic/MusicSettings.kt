package com.zariep.pithmusic

import android.content.SharedPreferences
import com.zariep.pithlib.settings.*
import com.zariep.pithlib.theme.Slot

const val SOURCE_URL = "https://github.com/pithapps/pithmusic"
const val DONATE_URL = "https://ko-fi.com/itszariep"

class MusicSettings : SettingsActivity() {
	override val prefs: SharedPreferences by lazy { Store.prefs(this) }
	override val info = AppInfo(help = R.string.help_text, desc = R.string.about_text, license = R.string.about_license, sourceUrl = SOURCE_URL, donateUrl = DONATE_URL)

	override val tree by lazy {
		SettingsTree(
			menu("root", R.string.n_root, 0,
				leaf("appearance", R.string.n_appearance, R.string.n_appearance_sum,
					Choice("theme", R.string.s_theme, 0, listOf(R.string.m_system, R.string.m_light, R.string.m_dark),
						listOf("system", "light", "dark"), "system"),
					ColorPref(Slot.BG.key, R.string.c_bg),
					ColorPref(Slot.BG2.key, R.string.c_bg2),
					ColorPref(Slot.FG.key, R.string.c_fg),
					ColorPref(Slot.ACCENT.key, R.string.c_accent),
					ColorPref(Slot.ON_ACCENT.key, R.string.c_on_accent),
					Act("share_theme", R.string.s_share_theme) { shareTheme() },
					Act("paste_theme", R.string.s_paste_theme) { pasteTheme() }
				),
				leaf("layout", R.string.n_layout, R.string.n_layout_sum,
					Header(R.string.h_tabs),
					Sw("tab_songs", R.string.tab_songs, 0, true),
					Sw("tab_albums", R.string.tab_albums, 0, true),
					Sw("tab_artists", R.string.tab_artists, 0, true),
					Sw("tab_playlists", R.string.tab_playlists, 0, true),
					Choice("ctrl_main", R.string.s_ctrl_main, 0, listOf(R.string.o_top, R.string.o_bottom), listOf("top", "bottom"), "bottom"),
					Choice("ctrl_player", R.string.s_ctrl_player, 0, listOf(R.string.o_top, R.string.o_bottom), listOf("top", "bottom"), "bottom")
				),
				leaf("behavior", R.string.n_behavior, R.string.n_behavior_sum,
					Sw("remember_shuffle", R.string.s_remember_shuffle, 0, false),
					Sw("ignore_numbers", R.string.s_ignore_numbers, R.string.s_ignore_numbers_sum, false),
					Sw("disable_notif", R.string.s_disable_notif, R.string.s_disable_notif_sum, false)
				)
			)
		)
	}

	override fun onSettingsImported() { Player.reloadPrefs() }
}
