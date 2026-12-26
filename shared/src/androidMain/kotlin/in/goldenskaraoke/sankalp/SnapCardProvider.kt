package `in`.goldenskaraoke.sankalp

import android.app.KeyguardManager
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import android.os.ProxyFileDescriptorCallback
import android.os.SystemClock
import android.os.storage.StorageManager
import android.provider.OpenableColumns
import android.system.ErrnoException
import android.system.OsConstants
import `in`.goldenskaraoke.sankalp.brain.SnapCardGrant
import java.io.FileNotFoundException
import java.util.UUID

/** A single read-only, seekable PNG kept in memory. No camera, media library or filesystem access. */
class SnapCardProvider : ContentProvider() {
    companion object {
        private const val MIME = "image/png"
        private const val NAME = "streak.png"
        private class Ticket(val grant: SnapCardGrant, val uri: Uri, val png: ByteArray)
        private var ticket: Ticket? = null
        private val worker by lazy { Handler(HandlerThread("GoldyCardShare").apply { start() }.looper) }
        private val accountChange = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
            if (key == null || key == "auth_user_id" ||
                (key == "auth_access_token" && prefs.getString(key, null).isNullOrBlank())) {
                synchronized(this) { ticket?.let { it.png.fill(0) }; ticket = null }
            }
        }

        private fun prefs(context: Context) = context.getSharedPreferences("goldy_v3_prefs", Context.MODE_PRIVATE)
        private fun account(context: Context): String? {
            val prefs = prefs(context)
            if (prefs.getString("auth_access_token", null).isNullOrBlank()) return null
            return prefs.getString("auth_user_id", null)
        }

        internal fun unlocked(context: Context): Boolean {
            val lock = context.getSystemService(KeyguardManager::class.java) ?: return false
            return !lock.isDeviceLocked && !lock.isKeyguardLocked &&
                context.getSystemService(PowerManager::class.java)?.isInteractive == true
        }

        @Synchronized
        internal fun publish(context: Context, owner: String, png: ByteArray): Uri {
            val app = context.applicationContext
            require(owner.isNotBlank() && owner == account(app) && unlocked(app))
            require(png.size in 8..8_000_000)
            ticket?.let { release(app, it.uri) }
            val token = UUID.randomUUID().toString()
            val uri = Uri.Builder().scheme("content").authority(app.packageName + ".streakcards")
                .appendPath(token).appendPath(NAME).build()
            prefs(app).registerOnSharedPreferenceChangeListener(accountChange)
            ticket = Ticket(SnapCardGrant(owner, token, SystemClock.elapsedRealtime()), uri, png.copyOf())
            worker.postDelayed({ release(app, uri) }, SnapCardGrant.LIFETIME_MS)
            return uri
        }

        @Synchronized
        internal fun release(context: Context, uri: Uri) {
            val item = ticket
            if (item?.uri == uri) {
                item.png.fill(0)
                ticket = null
                prefs(context).unregisterOnSharedPreferenceChangeListener(accountChange)
            }
            runCatching { context.revokeUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        }

        @Synchronized
        private fun current(context: Context, uri: Uri): Ticket? {
            val item = ticket ?: return null
            if (uri != item.uri) return null
            return item.takeIf { it.grant.valid(account(context), uri.pathSegments.firstOrNull().orEmpty(),
                unlocked(context), SystemClock.elapsedRealtime()) }
        }
    }

    override fun onCreate() = true

    override fun getType(uri: Uri): String? = if (context?.let { current(it, uri) } != null) MIME else null

    override fun query(
        uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?
    ): Cursor? {
        val item = current(context ?: return null, uri) ?: return null
        val keys = listOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        val columns = projection?.filter { it in keys } ?: keys
        return MatrixCursor(columns.toTypedArray(), 1).apply {
            val row = newRow()
            for (column in columns) row.add(if (column == OpenableColumns.DISPLAY_NAME) NAME else item.png.size)
        }
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val app = context ?: throw FileNotFoundException()
        if (mode != "r") throw FileNotFoundException()
        val length = current(app, uri)?.png?.size ?: throw FileNotFoundException()
        val storage = app.getSystemService(StorageManager::class.java) ?: throw FileNotFoundException()
        return storage.openProxyFileDescriptor(ParcelFileDescriptor.MODE_READ_ONLY, object : ProxyFileDescriptorCallback() {
            override fun onGetSize() = length.toLong()
            override fun onRead(offset: Long, size: Int, data: ByteArray): Int {
                if (offset < 0 || size < 0) throw ErrnoException("read", OsConstants.EINVAL)
                if (offset >= length) return 0
                return synchronized(Companion) {
                    val bytes = current(app, uri)?.png ?: throw ErrnoException("read", OsConstants.EACCES)
                    val start = offset.toInt()
                    val n = minOf(size, data.size, bytes.size - start)
                    bytes.copyInto(data, 0, start, start + n)
                    n
                }
            }
            override fun onRelease() = Unit
        }, worker)
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = throw UnsupportedOperationException()
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
}
