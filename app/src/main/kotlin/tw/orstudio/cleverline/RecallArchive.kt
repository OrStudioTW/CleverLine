package tw.orstudio.cleverline

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.lang.ref.WeakReference
import java.security.MessageDigest

/** Independent copies of received content. Never writes into LINE's chat database. */
class RecallArchive(private val host: Context) : SQLiteOpenHelper(host, "cleverline_recall_archive.db", null, 1) {
    data class Entry(val key: String, val text: String?, val created: Long, val image: File?)
    private var sourceDatabase = WeakReference<SQLiteDatabase>(null)
    enum class Capture { SAVED, EXISTING, INVALID_KEY, MISSING_ROW, NO_CONTENT, UNREADABLE_IMAGE, WRITE_FAILED }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE saved (item_key TEXT PRIMARY KEY, chat_key TEXT NOT NULL, body TEXT, created INTEGER NOT NULL, image_name TEXT, image_bytes INTEGER NOT NULL DEFAULT 0)")
        db.execSQL("CREATE INDEX saved_chat ON saved(chat_key, created DESC)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) =
        error("Unsupported archive schema")

    @Synchronized
    fun capture(lineDb: SQLiteDatabase, chatId: String, serverId: String): Capture {
        if (!ChatPrivacySettings.isSupportedChatId(chatId) || !serverId.matches(Regex("[0-9]{1,32}"))) return Capture.INVALID_KEY
        sourceDatabase = WeakReference(lineDb)
        val key = PrivacyKeys.hash("$chatId\n$serverId")
        readableDatabase.rawQuery("SELECT 1 FROM saved WHERE item_key=? LIMIT 1", arrayOf(key)).use {
            if (it.moveToFirst()) return Capture.EXISTING
        }
        // Optional columns are read only after the existing ownership gate has accepted this row.
        val selection = " FROM chat_history WHERE chat_id=? AND server_id=? LIMIT 1"
        val args = arrayOf(chatId, serverId)
        val source = try {
            lineDb.rawQuery("SELECT content, created_time, attachement_local_uri$selection", args).use { cursor ->
                if (!cursor.moveToFirst()) return Capture.MISSING_ROW
                Triple(cursor.getString(0), cursor.getLong(1), cursor.getString(2))
            }
        } catch (error: android.database.sqlite.SQLiteException) {
            lineDb.rawQuery("SELECT content, created_time$selection", args).use { cursor ->
                if (!cursor.moveToFirst()) return Capture.MISSING_ROW
                Triple(cursor.getString(0), cursor.getLong(1), null)
            }
        }
        val image = runCatching { copyImage(key, source.third) }.getOrNull()
        if (source.first.isNullOrEmpty() && image == null) {
            return if (source.third.isNullOrBlank()) Capture.NO_CONTENT else Capture.UNREADABLE_IMAGE
        }
        val values = ContentValues().apply {
            put("item_key", key)
            put("chat_key", PrivacyKeys.hash(chatId))
            put("body", source.first)
            put("created", source.second)
            put("image_name", image?.name)
            put("image_bytes", image?.length() ?: 0L)
        }
        return try {
            val inserted = writableDatabase.insertWithOnConflict("saved", null, values, SQLiteDatabase.CONFLICT_IGNORE)
            if (inserted < 0) image?.delete()
            if (inserted >= 0) Capture.SAVED else Capture.WRITE_FAILED
        } catch (error: Throwable) {
            image?.delete()
            throw error
        }
    }

    fun list(chatId: String, keyword: String, offset: Int, limit: Int): List<Entry> {
        if (!ChatPrivacySettings.isSupportedChatId(chatId)) return emptyList()
        val results = ArrayList<Entry>()
        readableDatabase.rawQuery(
            "SELECT item_key, body, created, image_name, image_bytes FROM saved WHERE chat_key=? " +
                "AND instr(lower(coalesce(body, '')), lower(?)) > 0 ORDER BY created DESC, item_key LIMIT ? OFFSET ?",
            arrayOf(PrivacyKeys.hash(chatId), keyword, limit.toString(), offset.toString()),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val key = cursor.getString(0)
                val name = cursor.getString(3)
                val file = if (name == "$key.img") File(imageDirectory(), name) else null
                results.add(Entry(key, cursor.getString(1), cursor.getLong(2),
                    file?.takeIf { it.isFile && it.length() == cursor.getLong(4) }))
            }
        }
        return results
    }

    @Synchronized
    fun localId(chatId: String, entry: Entry): Long? {
        if (!ChatPrivacySettings.isSupportedChatId(chatId)) return null
        fun lookup(database: SQLiteDatabase): Long? {
            return database.rawQuery(
                "SELECT id, server_id FROM chat_history WHERE chat_id=? AND created_time=?",
                arrayOf(chatId, entry.created.toString()),
            ).use { cursor ->
                RecallNavigation.match(chatId, entry.key, sequence {
                    while (cursor.moveToNext()) {
                        val server = cursor.getString(1) ?: continue
                        yield(cursor.getLong(0) to server)
                    }
                })
            }
        }
        sourceDatabase.get()?.takeIf { it.isOpen }?.let { return lookup(it) }
        val file = host.getDatabasePath("naver_line")
        if (!file.isFile) return null
        return SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use(::lookup)
    }

    @Synchronized
    fun delete(chatId: String, key: String): Boolean {
        if (!ChatPrivacySettings.isSupportedChatId(chatId) || !key.matches(Regex("[0-9a-f]{64}"))) return false
        val count = writableDatabase.delete("saved", "chat_key=? AND item_key=?", arrayOf(PrivacyKeys.hash(chatId), key))
        if (count > 0) File(imageDirectory(), "$key.img").delete()
        return count > 0
    }

    private fun imageDirectory(): File = File(host.filesDir, "cleverline-recalled-images").apply { mkdirs() }

    private fun copyImage(key: String, rawUri: String?): File? {
        if (rawUri.isNullOrBlank()) return null
        val uri = Uri.parse(rawUri)
        val path = when (uri.scheme) {
            null -> rawUri.takeIf { it.startsWith('/') }
            "file" -> uri.path
            else -> null
        }
        val source = path?.let { File(it).canonicalFile }
        if (source != null) {
            val roots = listOfNotNull(host.filesDir.parentFile, host.externalCacheDir,
                host.getExternalFilesDir(null)).map { it.canonicalFile }
            if (roots.none { source.path.startsWith(it.path + File.separator) } ||
                !source.isFile || source.length() !in 1..25_000_000L) return null
        } else if (uri.scheme != "content") return null
        val directory = imageDirectory()
        val pending = File(directory, "$key.pending")
        val final = File(directory, "$key.img")
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            val input: InputStream = if (source != null) FileInputStream(source)
                else host.contentResolver.openInputStream(uri) ?: return null
            var copied = 0L
            input.use {
                FileOutputStream(pending).use { output ->
                    val buffer = ByteArray(8192)
                    while (true) {
                        val read = it.read(buffer)
                        if (read < 0) break
                        copied += read
                        if (copied > 25_000_000L) return null
                        digest.update(buffer, 0, read)
                        output.write(buffer, 0, read)
                    }
                    output.fd.sync()
                }
            }
            if (copied == 0L || pending.length() != copied) return null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(pending.path, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0 || bounds.outMimeType !in
                setOf("image/jpeg", "image/png", "image/webp", "image/gif", "image/heif", "image/heic")) return null
            val check = MessageDigest.getInstance("SHA-256")
            FileInputStream(pending).use { input ->
                val buffer = ByteArray(8192)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    check.update(buffer, 0, read)
                }
            }
            if (!digest.digest().contentEquals(check.digest())) return null
            if (!pending.renameTo(final)) return null
            return final
        } finally {
            pending.delete()
        }
    }
}
