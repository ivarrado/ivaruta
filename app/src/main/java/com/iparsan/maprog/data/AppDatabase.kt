package com.iparsan.maprog.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Dao
abstract class TrailDao {
    @Query("SELECT * FROM trails WHERE saved = 0 ORDER BY createdAt DESC")
    abstract fun myTrails(): Flow<List<TrailEntity>>

    @Query("SELECT * FROM trails WHERE saved = 1 ORDER BY createdAt DESC")
    abstract fun savedTrails(): Flow<List<TrailEntity>>

    @Query("SELECT * FROM trails ORDER BY createdAt DESC")
    abstract fun allTrails(): Flow<List<TrailEntity>>

    @Query("SELECT * FROM trails WHERE id = :id")
    abstract suspend fun trail(id: Long): TrailEntity?

    @Query("SELECT * FROM trails WHERE id = :id")
    abstract fun trailFlow(id: Long): Flow<TrailEntity?>

    @Query("SELECT * FROM trails WHERE remoteId = :remoteId LIMIT 1")
    abstract suspend fun byRemoteId(remoteId: String): TrailEntity?

    @Query("SELECT * FROM trails WHERE saved = 0 ORDER BY createdAt")
    abstract suspend fun propias(): List<TrailEntity>

    @Query("SELECT * FROM trails WHERE pendingUpload = 1")
    abstract suspend fun pending(): List<TrailEntity>

    @Query("SELECT * FROM trails WHERE trazo = '' LIMIT 50")
    abstract suspend fun sinTrazo(): List<TrailEntity>

    @Query("UPDATE trails SET trazo = :trazo WHERE id = :id")
    abstract suspend fun ponTrazo(id: Long, trazo: String)

    @Insert
    abstract suspend fun insert(trail: TrailEntity): Long

    @Update
    abstract suspend fun update(trail: TrailEntity)

    @Delete
    abstract suspend fun delete(trail: TrailEntity)

    @Query("SELECT * FROM points WHERE trailId = :trailId ORDER BY seq")
    abstract suspend fun points(trailId: Long): List<PointEntity>

    @Insert
    abstract suspend fun insertPoints(points: List<PointEntity>)

    @Query("SELECT * FROM waypoints WHERE trailId = :trailId")
    abstract suspend fun waypoints(trailId: Long): List<WaypointEntity>

    @Insert
    abstract suspend fun insertWaypoints(wpts: List<WaypointEntity>)

    /** Fotos de los puntos de todas las rutas: las que no estén aquí sobran en el móvil. */
    @Query("SELECT photo FROM waypoints WHERE photo IS NOT NULL")
    abstract suspend fun fotos(): List<String>

    /** Una ruta igual que ya estaba (al importar dos veces el mismo archivo o recuperar una copia). */
    @Query("SELECT id FROM trails WHERE name = :nombre AND ABS(distanceM - :metros) < 2 AND ABS(elevGainM - :subida) < 2 AND createdAt / 1000 = :fecha / 1000 " +
        "AND EXISTS (SELECT 1 FROM points p WHERE p.trailId = trails.id AND p.seq = 0 AND ABS(p.lat - :lat) < 0.0001 AND ABS(p.lon - :lon) < 0.0001) LIMIT 1")
    abstract suspend fun repetida(nombre: String, metros: Double, subida: Double, fecha: Long, lat: Double, lon: Double): Long?

    @Query("DELETE FROM points WHERE trailId = :trailId")
    abstract suspend fun borraPuntos(trailId: Long)

    @Query("DELETE FROM waypoints WHERE trailId = :trailId")
    abstract suspend fun borraWaypoints(trailId: Long)

    @Transaction
    open suspend fun cambiaPuntos(trail: TrailEntity, points: List<PointEntity>, wpts: List<WaypointEntity>) {
        borraPuntos(trail.id); borraWaypoints(trail.id)
        insertPoints(points.mapIndexed { i, p -> p.copy(id = 0, trailId = trail.id, seq = i) })
        insertWaypoints(wpts.map { it.copy(id = 0, trailId = trail.id) })
        update(trail)
    }

    @Transaction
    open suspend fun insertFull(trail: TrailEntity, points: List<PointEntity>, wpts: List<WaypointEntity>): Long {
        val id = insert(trail)
        insertPoints(points.mapIndexed { i, p -> p.copy(id = 0, trailId = id, seq = i) })
        insertWaypoints(wpts.map { it.copy(id = 0, trailId = id) })
        return id
    }
}

@Dao
interface HechaDao {
    @Query("SELECT * FROM hechas")
    fun todas(): Flow<List<HechaEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun pon(h: HechaEntity)

    @Query("DELETE FROM hechas WHERE remoteId = :id")
    suspend fun quita(id: String)
}

@Dao
interface ListDao {
    @Query("SELECT * FROM lists ORDER BY createdAt DESC")
    fun lists(): Flow<List<ListEntity>>

    @Insert
    suspend fun insert(list: ListEntity): Long

    @Delete
    suspend fun delete(list: ListEntity)

    @Query("UPDATE lists SET name = :name WHERE id = :id")
    suspend fun rename(id: Long, name: String)

    @Query("SELECT listId FROM list_entries WHERE trailId = :trailId")
    fun listsOf(trailId: Long): Flow<List<Long>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun add(entry: ListEntryEntity)

    @Query("DELETE FROM list_entries WHERE listId = :listId AND trailId = :trailId")
    suspend fun remove(listId: Long, trailId: Long)

    @Query("SELECT t.* FROM trails t INNER JOIN list_entries e ON e.trailId = t.id WHERE e.listId = :listId ORDER BY t.createdAt DESC")
    fun trailsInList(listId: Long): Flow<List<TrailEntity>>

    @Query("SELECT COUNT(*) FROM list_entries WHERE listId = :listId")
    fun count(listId: Long): Flow<Int>
}

@Database(
    entities = [TrailEntity::class, PointEntity::class, WaypointEntity::class, ListEntity::class, ListEntryEntity::class, HechaEntity::class],
    version = 3,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun trails(): TrailDao
    abstract fun lists(): ListDao
    abstract fun hechas(): HechaDao

    companion object {
        /** 1 → 2 (Ivaruta 2.0): portada, lugar y silueta de cada ruta. */
        val DE_1_A_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                for (c in listOf("coverUrl", "coverAttribution", "coverPage", "ref", "place")) db.execSQL("ALTER TABLE trails ADD COLUMN $c TEXT")
                db.execSQL("ALTER TABLE trails ADD COLUMN trazo TEXT NOT NULL DEFAULT ''")
            }
        }

        /** Versión 3 (app 2.1): rutas planificadas y etapas hechas. */
        val DE_2_A_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE trails ADD COLUMN planned INTEGER NOT NULL DEFAULT 0")
                db.execSQL("CREATE TABLE IF NOT EXISTS `hechas` (`remoteId` TEXT NOT NULL, `nombre` TEXT NOT NULL, `ref` TEXT, `fecha` INTEGER NOT NULL, PRIMARY KEY(`remoteId`))")
            }
        }

        @Volatile private var instance: AppDatabase? = null
        fun get(context: Context): AppDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, "maprog.db")
                // Nunca borrar los datos al actualizar: cada versión nueva necesita su migración
                .addMigrations(DE_1_A_2, DE_2_A_3)
                .build().also { instance = it }
        }
    }
}
