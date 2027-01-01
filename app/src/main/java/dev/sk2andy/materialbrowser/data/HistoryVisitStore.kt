package dev.sk2andy.materialbrowser.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.DatabaseErrorHandler
import android.util.Log
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.net.URI
import java.security.MessageDigest
import java.util.Locale
import org.json.JSONArray

/** Android's persistent visit log. The database, not the bounded backup projection, is authoritative. */
internal class HistoryVisitStore private constructor(
    context: Context,
    legacyHistory: () -> List<HistoryEntry>,
) {
    private val helper = object : SQLiteOpenHelper(context, DATABASE_NAME, null, 1, DatabaseErrorHandler {
        // Never replace an unlimited visit store with a stale, bounded backup after corruption.
        Log.e("HistoryVisitStore", "Browsing history database is corrupt; preserving the file.")
    }) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL(
                """CREATE TABLE visits (
                    row_id INTEGER PRIMARY KEY,
                    entry_key TEXT NOT NULL UNIQUE,
                    profile TEXT NOT NULL,
                    canonical TEXT NOT NULL,
                    url TEXT NOT NULL,
                    title TEXT NOT NULL,
                    visited INTEGER NOT NULL,
                    visit_id TEXT NOT NULL,
                    host TEXT NOT NULL,
                    search_url TEXT NOT NULL,
                    search_title TEXT NOT NULL
                )""".trimIndent(),
            )
            db.execSQL("CREATE INDEX visits_time ON visits(visited DESC, row_id DESC)")
            db.execSQL("CREATE INDEX visits_profile_time ON visits(profile, visited DESC, row_id DESC)")
            db.execSQL("CREATE INDEX visits_document_time ON visits(profile, canonical, visited DESC)")
            db.execSQL("CREATE INDEX visits_host ON visits(profile, host, visited DESC)")
            db.execSQL(
                "CREATE TABLE trail_redactions (id TEXT PRIMARY KEY, tabs TEXT NOT NULL, since_time INTEGER NOT NULL, until_time INTEGER NOT NULL)",
            )
            // onCreate is transactional: a killed import cannot leave a partially migrated database.
            legacyHistory().asReversed().forEach { insert(db, it, normalizeTitle = false) }
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
    }

    private val database: SQLiteDatabase
        get() = helper.writableDatabase

    fun snapshot(): List<HistoryEntry> = query("SELECT $COLUMNS FROM visits ORDER BY $ORDER", emptyArray())

    fun recent(limit: Int): List<HistoryEntry> = query(
        "SELECT $COLUMNS FROM visits ORDER BY $ORDER LIMIT ?", arrayOf(limit.toString()),
    )

    fun profileIds(): Set<String> = database.rawQuery("SELECT DISTINCT profile FROM visits", null).use { cursor ->
        buildSet { while (cursor.moveToNext()) add(cursor.getString(0)) }
    }

    fun record(entry: HistoryEntry): Boolean = runCatching {
        insert(database, entry, normalizeTitle = true)
    }.getOrDefault(false)

    fun page(
        profileIds: Set<String>,
        query: String,
        distinct: Boolean,
        limit: Int,
        offset: Int,
    ): List<HistoryEntry> {
        if (profileIds.isEmpty()) return emptyList()
        val normalized = query.trim().lowercase(Locale.ROOT)
        val filter = "profile IN (${placeholders(profileIds.size)})" +
            if (normalized.isEmpty()) "" else " AND (instr(search_url, ?) > 0 OR instr(search_title, ?) > 0 OR instr(host, ?) > 0)"
        val args = profileIds.toList() + if (normalized.isEmpty()) emptyList() else List(3) { normalized }
        val selection = if (distinct) {
            "SELECT $COLUMNS FROM (SELECT *, ROW_NUMBER() OVER (PARTITION BY profile, canonical ORDER BY $ORDER) AS rank FROM visits WHERE $filter) WHERE rank = 1"
        } else {
            "SELECT $COLUMNS FROM visits WHERE $filter"
        }
        return query("$selection ORDER BY $ORDER LIMIT ? OFFSET ?", (args + listOf(limit.toString(), offset.toString())).toTypedArray())
    }

    fun suggestions(profileId: String, query: String, limit: Int): List<HistoryEntry> {
        val normalized = query.trim().lowercase(Locale.ROOT)
        if (normalized.isEmpty()) return query(
            """SELECT $COLUMNS FROM visits AS v WHERE profile = ? AND NOT EXISTS (
                SELECT 1 FROM visits AS newer WHERE newer.profile = v.profile AND newer.canonical = v.canonical
                AND (newer.visited > v.visited OR (newer.visited = v.visited AND newer.row_id > v.row_id))
                ) ORDER BY $ORDER LIMIT ?""".trimIndent(),
            arrayOf(profileId, limit.toString()),
        )
        // Rank exactly as BrowsingLibraryRules.suggestions; deduplicate each URL before limiting.
        val sql = """SELECT $COLUMNS FROM (
            SELECT *, ROW_NUMBER() OVER (PARTITION BY canonical ORDER BY score DESC, $ORDER) AS rank
            FROM (SELECT *, CASE
                WHEN instr(host, ?) = 1 THEN 4
                WHEN instr(search_title, ?) = 1 THEN 3
                WHEN instr(search_url, ?) = 1 THEN 2
                ELSE 1 END AS score
                FROM visits WHERE profile = ? AND
                (instr(host, ?) > 0 OR instr(search_title, ?) > 0 OR instr(search_url, ?) > 0))
            ) WHERE rank = 1 ORDER BY score DESC, $ORDER LIMIT ?""".trimIndent()
        return query(sql, arrayOf(normalized, normalized, normalized, profileId, normalized, normalized, normalized, limit.toString()))
    }

    fun domainCandidate(profileId: String, prefix: String): List<HistoryEntry> {
        val normalized = prefix.lowercase(Locale.ROOT)
        if (normalized.isEmpty()) return emptyList()
        return query(
            "SELECT $COLUMNS FROM visits WHERE profile = ? AND host >= ? AND host < ? AND length(host) > CAST(? AS INTEGER) ORDER BY $ORDER LIMIT 1",
            arrayOf(profileId, normalized, "$normalized\uFFFF", normalized.length.toString()),
        )
    }

    fun latestDocument(profileId: String, url: String, since: Long = Long.MIN_VALUE): HistoryEntry? {
        val canonical = CanonicalWebUrl.key(url) ?: return null
        return query(
            "SELECT $COLUMNS FROM visits WHERE profile = ? AND canonical = ? AND visited >= ? ORDER BY $ORDER LIMIT 1",
            arrayOf(profileId, canonical, since.toString()),
        ).firstOrNull()
    }

    fun boundaries(profileIds: Set<String>): List<HistoryEntry> = profileIds.flatMap { profileId ->
        query("SELECT $COLUMNS FROM visits WHERE profile = ? ORDER BY $ORDER LIMIT 1", arrayOf(profileId)) +
            query("SELECT $COLUMNS FROM visits WHERE profile = ? ORDER BY visited, row_id LIMIT 1", arrayOf(profileId))
    }.distinctBy(BrowsingHistoryRules::entryKey)

    fun hasRange(request: HistoryClearRequest): Boolean {
        if (request.profileIds.isEmpty()) return false
        return database.rawQuery(
            "SELECT 1 FROM visits WHERE profile IN (${placeholders(request.profileIds.size)}) AND visited >= ? AND visited < ? LIMIT 1",
            (request.profileIds.toList() + listOf(request.sinceInclusiveMillis.toString(), request.untilExclusiveMillis.toString())).toTypedArray(),
        ).use(Cursor::moveToFirst)
    }

    fun deleteEntries(entries: Collection<HistoryEntry>): Int? = mutate(null) { db ->
        entries.sumOf { entry ->
            db.delete("visits", "entry_key = ?", arrayOf(entryKey(entry)))
        }
    }

    fun deleteRange(request: HistoryClearRequest, redaction: PendingCandyTrailRedaction?): Int? {
        if (request.profileIds.isEmpty()) return 0
        return mutate(redaction) { db ->
            db.delete(
                "visits",
                "profile IN (${placeholders(request.profileIds.size)}) AND visited >= ? AND visited < ?",
                (request.profileIds.toList() + listOf(request.sinceInclusiveMillis.toString(), request.untilExclusiveMillis.toString())).toTypedArray(),
            )
        }
    }

    fun deleteAll(redaction: PendingCandyTrailRedaction? = null): Int? =
        mutate(redaction) { db -> db.delete("visits", null, null) }

    private fun mutate(redaction: PendingCandyTrailRedaction?, operation: (SQLiteDatabase) -> Int): Int? =
        runCatching {
            val db = database
            db.beginTransaction()
            try {
                val count = operation(db)
                if (redaction != null) insertRedaction(db, redaction)
                db.setTransactionSuccessful()
                count
            } finally {
                db.endTransaction()
            }
        }.getOrNull()

    private fun insertRedaction(db: SQLiteDatabase, redaction: PendingCandyTrailRedaction) {
        db.insertOrThrow("trail_redactions", null, ContentValues().apply {
            put("id", redaction.id)
            put("tabs", JSONArray(redaction.tabIds.toList()).toString())
            put("since_time", redaction.sinceInclusiveMillis)
            put("until_time", redaction.untilExclusiveMillis)
        })
    }

    fun replace(entries: List<HistoryEntry>, redaction: PendingCandyTrailRedaction? = null): Boolean =
        runCatching {
            val db = database
            db.beginTransaction()
            try {
                db.delete("visits", null, null)
                entries.asReversed().forEach { insert(db, it, normalizeTitle = false) }
                if (redaction != null) insertRedaction(db, redaction)
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
            true
        }.getOrDefault(false)

    fun pendingRedactions(): List<PendingCandyTrailRedaction> =
        database.rawQuery("SELECT id, tabs, since_time, until_time FROM trail_redactions", null).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    val tabs = JSONArray(cursor.getString(1))
                    add(PendingCandyTrailRedaction(
                        id = cursor.getString(0),
                        tabIds = buildSet { for (index in 0 until tabs.length()) add(tabs.getString(index)) },
                        sinceInclusiveMillis = cursor.getLong(2),
                        untilExclusiveMillis = cursor.getLong(3),
                    ))
                }
            }
        }

    fun acknowledgeRedaction(id: String): Boolean = runCatching {
        database.delete("trail_redactions", "id = ?", arrayOf(id))
        true
    }.getOrDefault(false)

    private fun query(sql: String, args: Array<String>): List<HistoryEntry> =
        database.rawQuery(sql, args).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(HistoryEntry(
                        url = cursor.getString(0),
                        title = cursor.getString(1),
                        lastVisitedAt = cursor.getLong(2),
                        profileId = cursor.getString(3),
                        visitId = cursor.getString(4),
                    ))
                }
            }
        }

    private fun insert(db: SQLiteDatabase, entry: HistoryEntry, normalizeTitle: Boolean): Boolean {
        val canonical = CanonicalWebUrl.key(entry.url) ?: return false
        if (entry.profileId.isBlank()) return false
        val host = runCatching { URI(entry.url).host?.removePrefix("www.") }.getOrNull().orEmpty()
        val title = if (normalizeTitle) entry.title.trim().ifEmpty { host.ifEmpty { entry.url } } else entry.title
        val values = ContentValues().apply {
            put("entry_key", entryKey(entry))
            put("profile", entry.profileId)
            put("canonical", canonical)
            put("url", entry.url)
            put("title", title)
            put("visited", entry.lastVisitedAt)
            put("visit_id", entry.visitId)
            put("host", host.lowercase(Locale.ROOT))
            put("search_url", entry.url.lowercase(Locale.ROOT))
            put("search_title", title.lowercase(Locale.ROOT))
        }
        return db.insertWithOnConflict("visits", null, values, SQLiteDatabase.CONFLICT_IGNORE) != -1L
    }

    private fun entryKey(entry: HistoryEntry): String =
        MessageDigest.getInstance("SHA-256")
            .digest(BrowsingHistoryRules.entryKey(entry).toByteArray(Charsets.UTF_8))
            .joinToString("") { byte -> (byte.toInt() and 0xff).toString(16).padStart(2, '0') }

    private fun placeholders(size: Int) = List(size) { "?" }.joinToString(",")

    companion object {
        internal const val DATABASE_NAME = "browsing_history.db"
        private const val COLUMNS = "url, title, visited, profile, visit_id"
        private const val ORDER = "visited DESC, row_id DESC"
        @Volatile private var instance: HistoryVisitStore? = null

        fun get(context: Context, legacyHistory: () -> List<HistoryEntry>): HistoryVisitStore =
            instance ?: synchronized(this) {
                instance ?: HistoryVisitStore(context.applicationContext, legacyHistory).also { instance = it }
            }

        internal fun closeForTesting() = synchronized(this) {
            instance?.helper?.close()
            instance = null
        }

        internal fun resetForTesting(context: Context) = synchronized(this) {
            closeForTesting()
            context.deleteDatabase(DATABASE_NAME)
        }
    }
}
