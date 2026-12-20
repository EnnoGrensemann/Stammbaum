package com.stammbaum.app.data.repository

import android.net.Uri
import com.stammbaum.app.data.cloud.CloudSyncManager
import com.stammbaum.app.data.export.ExportImportManager
import com.stammbaum.app.data.export.GedcomExporter
import com.stammbaum.app.data.local.PersonEntity
import com.stammbaum.app.data.local.RelationshipEntity
import com.stammbaum.app.data.local.StammbaumDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream

class StammbaumRepository(
    private val dao: StammbaumDao,
    val imageStorage: ImageStorageManager,
    private val cloudSync: CloudSyncManager? = null
) {
    val persons: Flow<List<PersonEntity>> = dao.observeAllPersons()
    val relationships: Flow<List<RelationshipEntity>> = dao.observeAllRelationships()

    suspend fun savePerson(person: PersonEntity) = withContext(Dispatchers.IO) {
        val updated = person.copy(updatedAt = System.currentTimeMillis())
        dao.insertPerson(updated)
        cloudSync?.pushPersonAsync(updated)
    }

    suspend fun updatePersonPositions(persons: List<PersonEntity>) = withContext(Dispatchers.IO) {
        dao.updatePersons(persons)
    }

    suspend fun deletePerson(person: PersonEntity) = withContext(Dispatchers.IO) {
        imageStorage.deletePortrait(person.photoPath)
        dao.deletePersonById(person.id)
        cloudSync?.deletePersonAsync(person.id)
    }

    suspend fun addRelationship(relationship: RelationshipEntity) = withContext(Dispatchers.IO) {
        dao.insertRelationship(relationship)
        cloudSync?.pushRelationshipAsync(relationship)
    }

    suspend fun deleteRelationship(relationshipId: String) = withContext(Dispatchers.IO) {
        dao.deleteRelationshipById(relationshipId)
        cloudSync?.deleteRelationshipAsync(relationshipId)
    }

    suspend fun recomputeAndSaveLayout(
        manualOrder: com.stammbaum.app.domain.AutoLayoutEngine.ManualLayoutOrder =
            cloudSync?.manualOrder?.value ?: com.stammbaum.app.domain.AutoLayoutEngine.ManualLayoutOrder()
    ) = withContext(Dispatchers.IO) {
        val allPersons = dao.getAllPersonsOnce()
        if (allPersons.isEmpty()) return@withContext
        var allRelationships = dao.getAllRelationshipsOnce()
        val redundantIds = com.stammbaum.app.domain.RelationshipResolver
            .findRedundantExtendedRelationshipIds(allRelationships)
        if (redundantIds.isNotEmpty()) {
            for (id in redundantIds) {
                dao.deleteRelationshipById(id)
            }
            allRelationships = dao.getAllRelationshipsOnce()
        }
        val updated = com.stammbaum.app.domain.AutoLayoutEngine.layout(
            persons = allPersons,
            relationships = allRelationships,
            forceAll = true,
            manualOrder = manualOrder
        )
        dao.updatePersons(updated)
    }

    suspend fun savePortraitFromUri(uri: Uri): String? = withContext(Dispatchers.IO) {
        imageStorage.saveImageFromUri(uri)
    }

    suspend fun savePortraitBitmap(bitmap: android.graphics.Bitmap): String? = withContext(Dispatchers.IO) {
        imageStorage.saveBitmapAsPortrait(bitmap)
    }

    suspend fun loadOrientedBitmapFromUri(uri: Uri): android.graphics.Bitmap? = withContext(Dispatchers.IO) {
        imageStorage.loadOrientedBitmapFromUri(uri)
    }

    suspend fun exportZip(outputStream: OutputStream) = withContext(Dispatchers.IO) {
        val allPersons = dao.getAllPersonsOnce()
        val allRelationships = dao.getAllRelationshipsOnce()
        ExportImportManager.exportToZip(
            outputStream = outputStream,
            persons = allPersons,
            relationships = allRelationships,
            imageReader = { fileName ->
                imageStorage.getPortraitFile(fileName)?.readBytes()
            }
        )
    }

    suspend fun importZipReplaceAll(inputStream: InputStream): Int = withContext(Dispatchers.IO) {
        val imported = ExportImportManager.importFromZip(inputStream)
        imageStorage.clearAllPortraits()
        for ((fileName, bytes) in imported.images) {
            imageStorage.saveRawImageBytes(bytes, fileName)
        }
        dao.replaceAllData(imported.persons, imported.relationships)
        imported.persons.size
    }

    suspend fun exportGedcom(outputStream: OutputStream) = withContext(Dispatchers.IO) {
        val allPersons = dao.getAllPersonsOnce()
        val allRelationships = dao.getAllRelationshipsOnce()
        val gedcom = GedcomExporter.export(allPersons, allRelationships)
        outputStream.write(gedcom.toByteArray(Charsets.UTF_8))
    }
}
