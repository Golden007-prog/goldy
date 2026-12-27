package `in`.goldenskaraoke.sankalp

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/** All launcher surfaces open a visible settings page. No service or action starts from a tile. */
class CursorTileService : TileService() {
    companion object {
        const val ACTION = "in.goldenskaraoke.sankalp.CURSOR_SETTINGS"

        fun intent(context: Context) = Intent(context, MainActivity::class.java)
            .setAction(ACTION).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)

        fun pending(context: Context): PendingIntent = PendingIntent.getActivity(context, 70, intent(context),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        if (isLocked) return
        if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(pending(this))
        else startActivity(intent(this))
    }
}
