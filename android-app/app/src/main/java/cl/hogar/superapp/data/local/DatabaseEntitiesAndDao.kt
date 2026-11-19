package cl.hogar.superapp.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Database

@Entity(tableName = "homes")
data class HomeEntity(
    @PrimaryKey val id: String,
    val name: String,
    val privacyEnabled: Boolean = true
)

@Entity(tableName = "sectors")
data class SectorEntity(
    @PrimaryKey val id: String,
    val homeId: String,
    val name: String,
    val locationCount: Int = 0
)

@Dao
interface MiHogarDao {
    @Insert
    suspend fun insertHome(home: HomeEntity)

    @Query("SELECT * FROM homes")
    suspend fun getHomes(): List<HomeEntity>

    @Insert
    suspend fun insertSector(sector: SectorEntity)

    @Query("SELECT * FROM sectors WHERE homeId = :homeId")
    suspend fun getSectors(homeId: String): List<SectorEntity>
}

@Database(entities = [HomeEntity::class, SectorEntity::class], version = 3)
abstract class MiHogarDatabase : RoomDatabase() {
    abstract fun dao(): MiHogarDao
}
