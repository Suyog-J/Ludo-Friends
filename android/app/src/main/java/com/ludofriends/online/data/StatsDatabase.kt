package com.ludofriends.online.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "match_history")
data class MatchHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val roomCode: String,
    val rank: Int,
    val color: String,
    val playerCount: Int,
    val capturesMade: Int,
    val sixesRolled: Int,
    val finishedTokens: Int,
    val won: Boolean,
    val timestampMs: Long
)

@Dao
interface MatchHistoryDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: MatchHistoryEntity)

    @Query("SELECT * FROM match_history ORDER BY timestampMs DESC LIMIT 50")
    fun observeRecent(): Flow<List<MatchHistoryEntity>>

    @Query("SELECT COUNT(*) FROM match_history")
    fun observeTotalMatches(): Flow<Int>

    @Query("SELECT COUNT(*) FROM match_history WHERE won = 1")
    fun observeTotalWins(): Flow<Int>

    @Query("SELECT COALESCE(SUM(capturesMade), 0) FROM match_history")
    fun observeTotalCaptures(): Flow<Int>

    @Query("DELETE FROM match_history")
    suspend fun clearAll()
}

@Database(entities = [MatchHistoryEntity::class], version = 1, exportSchema = false)
abstract class StatsDatabase : RoomDatabase() {
    abstract fun matchHistoryDao(): MatchHistoryDao

    companion object {
        @Volatile
        private var INSTANCE: StatsDatabase? = null

        fun getInstance(context: Context): StatsDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    StatsDatabase::class.java,
                    "ludo_friends_stats.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
