package com.stammbaum.app.data.export

import com.stammbaum.app.data.local.PersonEntity
import com.stammbaum.app.data.local.RelationshipEntity
import com.stammbaum.app.data.model.FlexibleDate
import com.stammbaum.app.data.model.Gender
import com.stammbaum.app.data.model.RelationshipType
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

@Serializable
data class StammbaumArchive(
    val schemaVersion: Int = 1,
    val exportedAt: Long = System.currentTimeMillis(),
    val app: String = "Stammbaum-Android",
    val persons: List<PersonEntity>,
    val relationships: List<RelationshipEntity>
)

data class ImportedArchiveResult(
    val persons: List<PersonEntity>,
    val relationships: List<RelationshipEntity>,
    val images: Map<String, ByteArray>
)

object ExportImportManager {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    const val ARCHIVE_JSON_ENTRY = "stammbaum.json"
    const val IMAGES_DIR_PREFIX = "images/"

    fun encodeArchiveToJson(
        persons: List<PersonEntity>,
        relationships: List<RelationshipEntity>,
        exportedAt: Long = System.currentTimeMillis()
    ): String {
        val archive = StammbaumArchive(
            schemaVersion = 1,
            exportedAt = exportedAt,
            persons = persons,
            relationships = relationships
        )
        return json.encodeToString(archive)
    }

    fun decodeArchiveFromJson(jsonString: String): StammbaumArchive {
        return json.decodeFromString<StammbaumArchive>(jsonString)
    }

    fun exportToZip(
        outputStream: OutputStream,
        persons: List<PersonEntity>,
        relationships: List<RelationshipEntity>,
        imageReader: (String) -> ByteArray?
    ) {
        val jsonContent = encodeArchiveToJson(persons, relationships)
        ZipOutputStream(outputStream).use { zos ->
            zos.putNextEntry(ZipEntry(ARCHIVE_JSON_ENTRY))
            zos.write(jsonContent.toByteArray(Charsets.UTF_8))
            zos.closeEntry()

            val exportedPhotos = mutableSetOf<String>()
            for (person in persons) {
                val photoName = person.photoPath ?: continue
                if (!exportedPhotos.add(photoName)) continue
                val bytes = imageReader(photoName) ?: continue
                zos.putNextEntry(ZipEntry("$IMAGES_DIR_PREFIX$photoName"))
                zos.write(bytes)
                zos.closeEntry()
            }
        }
    }

    fun importFromZip(inputStream: InputStream): ImportedArchiveResult {
        var jsonBytes: ByteArray? = null
        val images = mutableMapOf<String, ByteArray>()

        ZipInputStream(inputStream).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    val bytes = zis.readBytes()
                    when {
                        entry.name == ARCHIVE_JSON_ENTRY -> jsonBytes = bytes
                        entry.name.startsWith(IMAGES_DIR_PREFIX) -> {
                            val fileName = entry.name.removePrefix(IMAGES_DIR_PREFIX)
                            if (fileName.isNotBlank() && !fileName.contains("/") && !fileName.contains("..")) {
                                images[fileName] = bytes
                            }
                        }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        val rawJson = jsonBytes?.toString(Charsets.UTF_8)
            ?: throw IllegalArgumentException("Ungültiges Backup: stammbaum.json nicht gefunden.")

        val archive = decodeArchiveFromJson(rawJson)
        val validPersonIds = archive.persons.map { it.id }.toSet()
        val validRelationships = archive.relationships.filter {
            it.fromPersonId in validPersonIds && it.toPersonId in validPersonIds
        }

        return ImportedArchiveResult(
            persons = archive.persons,
            relationships = validRelationships,
            images = images
        )
    }
}

object GedcomExporter {
    private val monthNames = arrayOf(
        "JAN", "FEB", "MAR", "APR", "MAY", "JUN",
        "JUL", "AUG", "SEP", "OCT", "NOV", "DEC"
    )

    fun export(persons: List<PersonEntity>, relationships: List<RelationshipEntity>): String {
        val sb = StringBuilder()
        sb.appendLine("0 HEAD")
        sb.appendLine("1 SOUR Stammbaum-Android")
        sb.appendLine("1 GEDC")
        sb.appendLine("2 VERS 5.5.1")
        sb.appendLine("2 FORM LINEAGE-LINKED")
        sb.appendLine("1 CHAR UTF-8")

        val indiIdMap = persons.mapIndexed { idx, p -> p.id to "@I${idx + 1}@" }.toMap()

        // Group families by partner pairs + single parents
        data class FamilyGroup(
            val partner1: String?,
            val partner2: String?,
            val isMarried: Boolean,
            val isDivorced: Boolean,
            val children: MutableSet<String> = linkedSetOf()
        )

        val partnerships = relationships.filter { it.type == RelationshipType.PARTNERSHIP }
        val parentChild = relationships.filter { it.type == RelationshipType.PARENT_CHILD }

        val childToParents = mutableMapOf<String, MutableList<String>>()
        for (rel in parentChild) {
            childToParents.getOrPut(rel.toPersonId) { mutableListOf() }.add(rel.fromPersonId)
        }

        val families = mutableListOf<FamilyGroup>()
        val pairToFamily = mutableMapOf<Set<String>, FamilyGroup>()

        for (p in partnerships) {
            val pair = setOf(p.fromPersonId, p.toPersonId)
            val existing = pairToFamily[pair]
            if (existing == null) {
                val fg = FamilyGroup(
                    partner1 = p.fromPersonId,
                    partner2 = p.toPersonId,
                    isMarried = p.subType == "MARRIED",
                    isDivorced = p.subType == "DIVORCED" || p.subType == "SEPARATED"
                )
                pairToFamily[pair] = fg
                families.add(fg)
            }
        }

        val singleParentFamily = mutableMapOf<String, FamilyGroup>()
        for ((childId, parents) in childToParents) {
            if (parents.size >= 2) {
                val pair = setOf(parents[0], parents[1])
                val fg = pairToFamily.getOrPut(pair) {
                    FamilyGroup(parents[0], parents[1], isMarried = false, isDivorced = false)
                        .also { families.add(it) }
                }
                fg.children.add(childId)
            } else if (parents.size == 1) {
                val parentId = parents[0]
                val fg = singleParentFamily.getOrPut(parentId) {
                    FamilyGroup(parentId, null, isMarried = false, isDivorced = false)
                        .also { families.add(it) }
                }
                fg.children.add(childId)
            }
        }

        val personFamC = mutableMapOf<String, MutableList<String>>()
        val personFamS = mutableMapOf<String, MutableList<String>>()

        families.forEachIndexed { idx, fg ->
            val famId = "@F${idx + 1}@"
            fg.partner1?.let { personFamS.getOrPut(it) { mutableListOf() }.add(famId) }
            fg.partner2?.let { personFamS.getOrPut(it) { mutableListOf() }.add(famId) }
            fg.children.forEach { personFamC.getOrPut(it) { mutableListOf() }.add(famId) }
        }

        for (person in persons) {
            val indiId = indiIdMap[person.id] ?: continue
            sb.appendLine("0 $indiId INDI")
            val surname = person.lastName.trim()
            val given = person.firstName.trim()
            sb.appendLine("1 NAME $given /$surname/")
            if (given.isNotEmpty()) sb.appendLine("2 GIVN $given")
            if (surname.isNotEmpty()) sb.appendLine("2 SURN $surname")
            if (!person.birthName.isNullOrBlank()) {
                sb.appendLine("1 NAME $given /${person.birthName.trim()}/")
                sb.appendLine("2 TYPE birth")
            }
            when (person.gender) {
                Gender.MALE -> sb.appendLine("1 SEX M")
                Gender.FEMALE -> sb.appendLine("1 SEX F")
                Gender.DIVERSE -> sb.appendLine("1 SEX X")
                Gender.UNSPECIFIED -> Unit
            }
            formatGedcomDate(person.birthDate)?.let { d ->
                sb.appendLine("1 BIRT")
                sb.appendLine("2 DATE $d")
            }
            formatGedcomDate(person.deathDate)?.let { d ->
                sb.appendLine("1 DEAT")
                sb.appendLine("2 DATE $d")
            }
            if (!person.notes.isNullOrBlank()) {
                sb.appendLine("1 NOTE ${person.notes.replace("\n", " ")}")
            }
            personFamC[person.id]?.forEach { famId ->
                sb.appendLine("1 FAMC $famId")
            }
            personFamS[person.id]?.forEach { famId ->
                sb.appendLine("1 FAMS $famId")
            }
        }

        families.forEachIndexed { idx, fg ->
            val famId = "@F${idx + 1}@"
            sb.appendLine("0 $famId FAM")
            fg.partner1?.let { id -> indiIdMap[id]?.let { sb.appendLine("1 HUSB $it") } }
            fg.partner2?.let { id -> indiIdMap[id]?.let { sb.appendLine("1 WIFE $it") } }
            if (fg.isMarried) sb.appendLine("1 MARR Y")
            if (fg.isDivorced) sb.appendLine("1 DIV Y")
            fg.children.forEach { cid -> indiIdMap[cid]?.let { sb.appendLine("1 CHIL $it") } }
        }

        sb.appendLine("0 TRLR")
        return sb.toString()
    }

    private fun formatGedcomDate(date: FlexibleDate?): String? {
        if (date == null || date.isEmpty) return null
        val core = buildString {
            if (date.day != null) append("${date.day} ")
            if (date.month != null && date.month in 1..12) append("${monthNames[date.month - 1]} ")
            if (date.year != null) append("${date.year}")
        }.trim()
        if (core.isEmpty()) return null
        return if (date.isApproximate) "ABT $core" else core
    }
}
