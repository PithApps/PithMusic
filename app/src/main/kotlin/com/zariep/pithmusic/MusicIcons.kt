package com.zariep.pithmusic

import com.zariep.pithlib.theme.Icons
import com.zariep.pithlib.theme.icon

fun registerMusicIcons() = Icons.register(
	icon("play", android.R.drawable.ic_media_play) { move(7f, 5f); line(19f, 12f); line(7f, 19f); close(); fill() },
	icon("pause", android.R.drawable.ic_media_pause) { box(6f, 5f, 10f, 19f); box(14f, 5f, 18f, 19f) },
	icon("prev", android.R.drawable.ic_media_previous) {
		mirror(); move(5f, 6f); line(14f, 12f); line(5f, 18f); close(); fill(); segment(18f, 6f, 18f, 18f)
	},
	icon("next", android.R.drawable.ic_media_next) {
		move(5f, 6f); line(14f, 12f); line(5f, 18f); close(); fill(); segment(18f, 6f, 18f, 18f)
	},
	icon("left") { move(15f, 6f); line(9f, 12f); line(15f, 18f); stroke() },
	icon("up") { move(6f, 15f); line(12f, 9f); line(18f, 15f); stroke() },
	icon("down") { move(6f, 9f); line(12f, 15f); line(18f, 9f); stroke() },
	icon("drag") { segment(5f, 7f, 19f, 7f); segment(5f, 12f, 19f, 12f); segment(5f, 17f, 19f, 17f) },
	icon("shuffle") {
		move(3f, 7f); line(7f, 7f); line(15f, 17f); line(21f, 17f)
		move(3f, 17f); line(7f, 17f); line(15f, 7f); line(21f, 7f)
		move(18f, 4f); line(21f, 7f); line(18f, 10f)
		move(18f, 14f); line(21f, 17f); line(18f, 20f)
		stroke()
	},
	icon("repeat") { repeatArrows() },
	icon("repeat_one") { repeatArrows(); move(11f, 11f); line(12.5f, 10f); line(12.5f, 14f); stroke() }
)

private fun com.zariep.pithlib.theme.IconScope.repeatArrows() {
	move(4f, 12f); line(4f, 10f); quad(4f, 7f, 7f, 7f); line(20f, 7f)
	move(17f, 4f); line(20f, 7f); line(17f, 10f)
	move(20f, 12f); line(20f, 14f); quad(20f, 17f, 17f, 17f); line(4f, 17f)
	move(7f, 14f); line(4f, 17f); line(7f, 20f)
	stroke()
}
