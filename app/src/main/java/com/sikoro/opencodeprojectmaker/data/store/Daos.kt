package com.sikoro.opencodeprojectmaker.data.store

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface ProjectDao {

    @Query("SELECT * FROM projects ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<ProjectEntity>>

    @Query("SELECT * FROM projects WHERE id = :id")
    fun observe(id: String): Flow<ProjectEntity?>

    @Query("SELECT * FROM projects WHERE id = :id")
    suspend fun get(id: String): ProjectEntity?

    @Upsert
    suspend fun upsert(project: ProjectEntity)

    @Query("DELETE FROM projects WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface GeneratedFileDao {

    @Query("SELECT * FROM generated_files WHERE projectId = :projectId ORDER BY path")
    fun observeAll(projectId: String): Flow<List<GeneratedFileEntity>>

    @Query("SELECT * FROM generated_files WHERE projectId = :projectId ORDER BY path")
    suspend fun all(projectId: String): List<GeneratedFileEntity>

    @Upsert
    suspend fun upsertAll(files: List<GeneratedFileEntity>)

    @Query("DELETE FROM generated_files WHERE projectId = :projectId AND path = :path")
    suspend fun delete(projectId: String, path: String)

    @Query("DELETE FROM generated_files WHERE projectId = :projectId")
    suspend fun deleteAll(projectId: String)
}

@Dao
interface TaskDao {

    @Query("SELECT * FROM generation_tasks WHERE projectId = :projectId ORDER BY orderIndex")
    fun observeAll(projectId: String): Flow<List<TaskEntity>>

    @Query("SELECT * FROM generation_tasks WHERE projectId = :projectId ORDER BY orderIndex")
    suspend fun all(projectId: String): List<TaskEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(tasks: List<TaskEntity>)

    @Upsert
    suspend fun upsert(task: TaskEntity)

    @Query("DELETE FROM generation_tasks WHERE projectId = :projectId")
    suspend fun deleteAll(projectId: String)
}
