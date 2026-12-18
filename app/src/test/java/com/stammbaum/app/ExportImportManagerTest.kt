package com.stammbaum.app

import com.google.common.truth.Truth.assertThat
import com.stammbaum.app.data.export.ExportImportManager
import com.stammbaum.app.data.export.GedcomExporter
import com.stammbaum.app.data.local.PersonEntity
import com.stammbaum.app.data.local.RelationshipEntity
import com.stammbaum.app.data.model.FlexibleDate
import com.stammbaum.app.data.model.Gender
import com.stammbaum.app.data.model.PartnershipSubType
import com.stammbaum.app.data.model.RelationshipType
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class ExportImportManagerTest {

    @Test
    fun zipExportAndImportPreservesPersonsRelationshipsPositionsAndImages() {
        val p1 = PersonEntity(
            id = "id-1",
            firstName = "Anna",
            lastName = "Müller",
            birthName = "Schmidt",
            gender = Gender.FEMALE,
            birthDate = FlexibleDate(14, 5, 1952, false),
            photoPath = "anna.jpg",
            posX = 120f,
            posY = -40f,
            isPinnedPosition = true
        )
        val p2 = PersonEntity(
            id = "id-2",
            firstName = "Max",
            lastName = "Müller",
            gender = Gender.MALE,
            posX = 400f,
            posY = -40f
        )
        val rel = RelationshipEntity(
            id = "rel-1",
            fromPersonId = "id-1",
            toPersonId = "id-2",
            type = RelationshipType.PARTNERSHIP,
            subType = PartnershipSubType.MARRIED.name
        )

        val fakeImageBytes = byteArrayOf(1, 2, 3, 4, 5)
        val baos = ByteArrayOutputStream()
        ExportImportManager.exportToZip(
            outputStream = baos,
            persons = listOf(p1, p2),
            relationships = listOf(rel),
            imageReader = { name -> if (name == "anna.jpg") fakeImageBytes else null }
        )

        val imported = ExportImportManager.importFromZip(ByteArrayInputStream(baos.toByteArray()))
        assertThat(imported.persons).hasSize(2)
        assertThat(imported.relationships).hasSize(1)
        assertThat(imported.persons[0].birthName).isEqualTo("Schmidt")
        assertThat(imported.persons[0].posX).isEqualTo(120f)
        assertThat(imported.persons[0].isPinnedPosition).isTrue()
        assertThat(imported.images["anna.jpg"]).isEqualTo(fakeImageBytes)

        val gedcom = GedcomExporter.export(listOf(p1, p2), listOf(rel))
        assertThat(gedcom).contains("0 HEAD")
        assertThat(gedcom).contains("1 NAME Anna /Müller/")
        assertThat(gedcom).contains("1 MARR Y")
        assertThat(gedcom).contains("0 TRLR")
    }
}
