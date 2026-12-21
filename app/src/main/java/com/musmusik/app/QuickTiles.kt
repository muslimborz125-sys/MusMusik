package com.musmusik.app

import android.content.Context
import android.graphics.drawable.Icon
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/**
 * Quick-settings tiles for playback and favorites.
 *
 * Registered in AndroidManifest with BIND_QUICK_SETTINGS_TILE. They use the
 * same PlayerEngine actions as the player buttons and persist favorite state
 * in the same "fav_<uri>" preference keys as the in-app heart.
 */
abstract class PlayerTileService : TileService() {

    protected abstract fun tileLabel(): String
    protected abstract fun tileIcon(active: Boolean): Int
    protected open fun isTileActive(): Boolean = PlayerEngine.isPrepared
    protected abstract fun performAction()

    private fun updateTile() {
        val tile: Tile = qsTile ?: return
        try {
            val active = isTileActive()
            tile.label = tileLabel()
            tile.icon = Icon.createWithResource(this, tileIcon(active))
            tile.state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            tile.updateTile()
        } catch (_: Exception) {
        }
    }

    override fun onStartListening() {
        super.onStartListening()
        updateTile()
    }

    override fun onClick() {
        super.onClick()
        try {
            performAction()
        } catch (_: Exception) {
        }
        updateTile()
    }
}

class NextTileService : PlayerTileService() {
    override fun tileLabel(): String = "Вперёд"
    override fun tileIcon(active: Boolean): Int = R.drawable.ic_next
    override fun isTileActive(): Boolean =
        PlayerEngine.isPrepared && PlayerEngine.queuePos < PlayerEngine.queueSize() - 1
    override fun performAction() { PlayerEngine.playNext() }
}

class PrevTileService : PlayerTileService() {
    override fun tileLabel(): String = "Назад"
    override fun tileIcon(active: Boolean): Int = R.drawable.ic_prev
    override fun isTileActive(): Boolean =
        PlayerEngine.isPrepared && (PlayerEngine.queuePos > 0 || PlayerEngine.position() > 3000)
    override fun performAction() { PlayerEngine.playPrev() }
}

class StopTileService : PlayerTileService() {
    override fun tileLabel(): String = "Остановить"
    override fun tileIcon(active: Boolean): Int = R.drawable.ic_close
    override fun isTileActive(): Boolean = PlayerEngine.isPlaying()
    override fun performAction() {
        val ctx = applicationContext
        val uri = PlayerEngine.currentUri()
        if (uri != null) {
            ctx.getSharedPreferences("musmusik", Context.MODE_PRIVATE)
                .edit().putInt("last_pos", PlayerEngine.position()).apply()
        }
        PlayerEngine.stop()
    }
}

class FavoriteTileService : PlayerTileService() {
    override fun tileLabel(): String = "В избранное"
    override fun tileIcon(active: Boolean): Int =
        if (active) R.drawable.heart_filled else R.drawable.heart_empty
    override fun isTileActive(): Boolean {
        val uri = PlayerEngine.currentUri() ?: return false
        return applicationContext.getSharedPreferences("musmusik", Context.MODE_PRIVATE)
            .getBoolean("fav_$uri", false)
    }
    override fun performAction() {
        val uri = PlayerEngine.currentUri() ?: return
        val prefs = applicationContext.getSharedPreferences("musmusik", Context.MODE_PRIVATE)
        val fav = prefs.getBoolean("fav_$uri", false)
        val edit = prefs.edit().putBoolean("fav_$uri", !fav)
        if (!fav) edit.putLong("favtime_$uri", System.currentTimeMillis())
        else edit.remove("favtime_$uri")
        edit.apply()
    }
}
