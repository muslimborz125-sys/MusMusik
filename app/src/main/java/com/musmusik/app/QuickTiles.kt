package com.musmusik.app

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

    private val listener: () -> Unit = { updateTile() }

    private fun updateTile() {
        val tile: Tile = qsTile ?: return
        try {
            val active = isTileActive()
            tile.label = tileLabel()
            tile.icon = Icon.createWithResource(this, tileIcon(active))
            tile.state = when {
                !PlayerEngine.isPrepared || (this is NextTileService && !PlayerEngine.canAdvance()) -> Tile.STATE_UNAVAILABLE
                active -> Tile.STATE_ACTIVE
                else -> Tile.STATE_INACTIVE
            }
            tile.updateTile()
        } catch (_: Exception) {
        }
    }

    override fun onStartListening() {
        super.onStartListening()
        PlayerEngine.addListener(listener)
        updateTile()
    }

    override fun onStopListening() {
        PlayerEngine.removeListener(listener)
        super.onStopListening()
    }

    override fun onDestroy() {
        PlayerEngine.removeListener(listener)
        super.onDestroy()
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
        PlayerEngine.isPrepared && PlayerEngine.canAdvance()
    override fun performAction() { PlayerEngine.playNext() }
}

class PrevTileService : PlayerTileService() {
    override fun tileLabel(): String = "Назад"
    override fun tileIcon(active: Boolean): Int = R.drawable.ic_prev
    override fun isTileActive(): Boolean =
        PlayerEngine.isPrepared
    override fun performAction() { PlayerEngine.playPrev() }
}

class StopTileService : PlayerTileService() {
    override fun tileLabel(): String = "Остановить"
    override fun tileIcon(active: Boolean): Int = R.drawable.ic_close
    override fun performAction() = PlayerEngine.stop()
}

class PlayPauseTileService : PlayerTileService() {
    override fun tileLabel() = if (PlayerEngine.isPlaying()) "Пауза" else "Играть"
    override fun tileIcon(active: Boolean) = if (active) R.drawable.ic_pause else R.drawable.ic_play
    override fun isTileActive() = PlayerEngine.isPlaying()
    override fun performAction() {
        if (PlayerEngine.isPlaying()) PlayerEngine.pause() else PlayerEngine.resume()
    }
}

class FavoriteTileService : PlayerTileService() {
    override fun tileLabel() = if (isTileActive()) "Убрать из избранного" else "В избранное"
    override fun tileIcon(active: Boolean) =
        if (active) R.drawable.heart_filled else R.drawable.heart_empty
    override fun isTileActive() = PlayerEngine.isFavorite()
    override fun performAction() = PlayerEngine.toggleFavorite()
}
