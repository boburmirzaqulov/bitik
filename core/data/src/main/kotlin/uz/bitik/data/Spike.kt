package uz.bitik.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase

@Entity data class SpikeRow(@PrimaryKey val id: String, val json: String)
@Dao interface SpikeDao { @Query("SELECT * FROM SpikeRow") suspend fun all(): List<SpikeRow> }
@Database(entities = [SpikeRow::class], version = 1, exportSchema = false) abstract class SpikeDb : RoomDatabase() { abstract fun dao(): SpikeDao }
