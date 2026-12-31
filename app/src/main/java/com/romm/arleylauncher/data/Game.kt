package com.romm.arleylauncher.data

import androidx.room.*

@Entity(tableName = "games", indices = [Index(value = ["stableId"], unique = true)])
data class Game(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val stableId: String,
    val title: String,
    val system: String,
    val extension: String,
    val fakeRomUri: String,
    val downloadUrl: String,
    val isFavorite: Boolean = false,
    val lastPlayed: Long = 0,
    val playCount: Int = 0,
    val artworkUrl: String? = null
)

@Dao
interface GameDao {
    @Query("SELECT * FROM games ORDER BY system COLLATE NOCASE, title COLLATE NOCASE")
    suspend fun all(): List<Game>

    @Query("SELECT DISTINCT system FROM games ORDER BY system COLLATE NOCASE")
    suspend fun systems(): List<String>

    @Query("SELECT * FROM games WHERE system = :system ORDER BY title COLLATE NOCASE")
    suspend fun bySystem(system: String): List<Game>

    @Query("SELECT COUNT(*) FROM games WHERE system = :system")
    suspend fun countForSystem(system: String): Int

    @Query("SELECT * FROM games WHERE title LIKE '%' || :query || '%' OR system LIKE '%' || :query || '%' ORDER BY title COLLATE NOCASE")
    suspend fun search(query: String): List<Game>

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsertAll(games: List<Game>)

    @Query("UPDATE games SET isFavorite = :favorite WHERE id = :id")
    suspend fun setFavorite(id: Long, favorite: Boolean)

    @Query("UPDATE games SET lastPlayed = :played, playCount = playCount + 1 WHERE id = :id")
    suspend fun markPlayed(id: Long, played: Long)

    @Query("SELECT * FROM games WHERE isFavorite = 1 ORDER BY title COLLATE NOCASE")
    suspend fun favorites(): List<Game>

    @Query("SELECT * FROM games WHERE lastPlayed > 0 ORDER BY lastPlayed DESC")
    suspend fun recent(): List<Game>

    @Query("UPDATE games SET artworkUrl = :url WHERE id = :id")
    suspend fun updateArtwork(id: Long, url: String?)
}

@Database(entities = [Game::class], version = 1, exportSchema = true)
abstract class LauncherDatabase : RoomDatabase() {
    abstract fun games(): GameDao
}
