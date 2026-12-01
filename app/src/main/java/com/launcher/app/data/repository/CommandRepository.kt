package com.launcher.app.data.repository

import com.launcher.app.data.local.CustomCommandDao
import com.launcher.app.data.local.CustomCommandEntity
import com.launcher.app.domain.TerminalCommand
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

class CommandRepository(
    private val customCommandDao: CustomCommandDao
) {
    val commands: Flow<List<TerminalCommand>> = customCommandDao.observeAll().map { list ->
        list.map { it.toDomain() }
    }

    suspend fun ensureDefaultCommandsSeeded() = withContext(Dispatchers.IO) {
        if (customCommandDao.count() == 0) {
            customCommandDao.insertAll(DEFAULT_COMMANDS)
        }
    }

    suspend fun getAllEntities(): List<CustomCommandEntity> = withContext(Dispatchers.IO) {
        customCommandDao.getAll()
    }

    suspend fun saveCommand(
        id: Long = 0L,
        prefix: String,
        label: String,
        urlTemplate: String,
        isPinnedChip: Boolean
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val cleanPrefix = prefix.trim().lowercase()
        val cleanLabel = label.trim()
        val cleanTemplate = urlTemplate.trim()

        if (cleanPrefix.isEmpty() || cleanPrefix.contains(' ') || cleanPrefix == "=" || cleanPrefix == "!") {
            return@withContext Result.failure(
                IllegalArgumentException("Prefix harus satu kata tanpa spasi dan bukan '=' atau '!'")
            )
        }
        if (cleanLabel.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Label tidak boleh kosong"))
        }
        if (!cleanTemplate.contains("{query}")) {
            return@withContext Result.failure(
                IllegalArgumentException("URL Template wajib menyertakan placeholder {query}")
            )
        }

        val entity = CustomCommandEntity(
            id = id,
            prefix = cleanPrefix,
            label = cleanLabel,
            urlTemplate = cleanTemplate,
            isPinnedChip = isPinnedChip
        )
        if (id == 0L) {
            customCommandDao.insert(entity)
        } else {
            customCommandDao.update(entity)
        }
        Result.success(Unit)
    }

    suspend fun togglePinned(command: TerminalCommand) = withContext(Dispatchers.IO) {
        customCommandDao.update(
            CustomCommandEntity(
                id = command.id,
                prefix = command.prefix,
                label = command.label,
                urlTemplate = command.urlTemplate,
                isPinnedChip = !command.isPinnedChip
            )
        )
    }

    suspend fun deleteCommand(command: TerminalCommand) = withContext(Dispatchers.IO) {
        customCommandDao.delete(
            CustomCommandEntity(
                id = command.id,
                prefix = command.prefix,
                label = command.label,
                urlTemplate = command.urlTemplate,
                isPinnedChip = command.isPinnedChip
            )
        )
    }

    suspend fun replaceAll(entities: List<CustomCommandEntity>) = withContext(Dispatchers.IO) {
        customCommandDao.deleteAll()
        if (entities.isEmpty()) {
            customCommandDao.insertAll(DEFAULT_COMMANDS)
        } else {
            customCommandDao.insertAll(entities.map { it.copy(id = 0L) })
        }
    }

    private fun CustomCommandEntity.toDomain() = TerminalCommand(
        id = id,
        prefix = prefix,
        label = label,
        urlTemplate = urlTemplate,
        isPinnedChip = isPinnedChip
    )

    companion object {
        val DEFAULT_COMMANDS = listOf(
            CustomCommandEntity(
                prefix = "g",
                label = "Google",
                urlTemplate = "https://www.google.com/search?q={query}",
                isPinnedChip = true
            ),
            CustomCommandEntity(
                prefix = "yt",
                label = "YouTube",
                urlTemplate = "https://www.youtube.com/results?search_query={query}",
                isPinnedChip = true
            ),
            CustomCommandEntity(
                prefix = "wiki",
                label = "Wikipedia",
                urlTemplate = "https://id.wikipedia.org/w/index.php?search={query}",
                isPinnedChip = true
            ),
            CustomCommandEntity(
                prefix = "maps",
                label = "Google Maps",
                urlTemplate = "https://www.google.com/maps/search/?api=1&query={query}",
                isPinnedChip = true
            )
        )
    }
}
