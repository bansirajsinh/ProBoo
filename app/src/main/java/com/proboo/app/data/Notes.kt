package com.proboo.app.data

import androidx.room.*
import java.util.UUID
import kotlinx.coroutines.flow.Flow

/** A calendar date is a local ISO day, independent of time zone changes. */
@Entity(tableName="notes", indices=[Index("day"), Index("trashed","pinned","updated")])
data class Note(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val title: String = "",
    val body: String = "",
    val day: String? = null,
    val pinned: Boolean = false,
    val trashed: Boolean = false,
    val updated: Long = System.currentTimeMillis()
) {
    val blank get() = title.isBlank() && body.isBlank()
}

data class NotePreview(val id: String, val title: String, val preview: String, val day: String?,
                       val pinned: Boolean, val trashed: Boolean, val updated: Long) {
    val label get() = title.ifBlank { preview.lineSequence().firstOrNull { it.isNotBlank() } ?: "Untitled" }
}

private const val PREVIEWS = "SELECT id,title,substr(body,1,160) AS preview,day,pinned,trashed,updated FROM notes "
private const val ORDER = " ORDER BY pinned DESC,updated DESC,id"

@Dao
interface NoteDao {
    @Query(PREVIEWS + "WHERE trashed=:trash AND (:day IS NULL OR day=:day) AND " +
        "(:query='' OR instr(lower(title),lower(:query))>0 OR instr(lower(body),lower(:query))>0)" + ORDER)
    fun list(day: String? = null, trash: Boolean = false, query: String = ""): Flow<List<NotePreview>>

    @Query(PREVIEWS + "WHERE trashed=0 AND day IS NOT NULL" + ORDER)
    fun calendar(): Flow<List<NotePreview>>

    @Query(PREVIEWS + "WHERE trashed=0" + ORDER + " LIMIT 10")
    suspend fun latest(): List<NotePreview>

    @Query("SELECT * FROM notes WHERE id=:id")
    suspend fun get(id: String): Note?

    @Upsert suspend fun put(note: Note)
    @Query("UPDATE notes SET pinned=:pin WHERE id=:id AND trashed=0")
    suspend fun pin(id: String, pin: Boolean)
    @Query("UPDATE notes SET trashed=:value WHERE id=:id")
    suspend fun trash(id: String, value: Boolean)
    @Query("DELETE FROM notes WHERE id=:id AND trashed=1")
    suspend fun purge(id: String)
}
