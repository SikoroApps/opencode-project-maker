package com.sikoro.opencodeprojectmaker.data.store

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "projects")
data class ProjectEntity(
    @PrimaryKey val id: String,
    val name: String,
    val packageId: String,
    val idea: String,
    val status: String,
    val stage: String,
    val planJson: String? = null,
    val sessionId: String? = null,
    val currentProvider: String? = null,
    val currentModel: String? = null,
    val buildStatus: String,
    val stageStatusesJson: String = "{}",
    val createdAt: Long,
    val updatedAt: Long
)

@Entity(
    tableName = "generated_files",
    primaryKeys = ["projectId", "path"],
    indices = [Index("projectId")]
)
data class GeneratedFileEntity(
    val projectId: String,
    val path: String,
    val content: String,
    val updatedAt: Long
)

@Entity(tableName = "generation_tasks", indices = [Index("projectId")])
data class TaskEntity(
    @PrimaryKey val id: String,
    val projectId: String,
    val orderIndex: Int,
    val title: String,
    val detail: String,
    val status: String,
    val updatedAt: Long
)
