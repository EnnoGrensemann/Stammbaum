package com.stammbaum.app.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.stammbaum.app.data.model.FlexibleDate
import com.stammbaum.app.data.model.Gender
import com.stammbaum.app.data.model.RelationshipType
import kotlinx.serialization.Serializable
import java.util.UUID

@Entity(tableName = "persons")
@Serializable
data class PersonEntity(
    @PrimaryKey
    val id: String = UUID.randomUUID().toString(),
    val firstName: String,
    val lastName: String,
    val birthName: String? = null,
    val gender: Gender = Gender.UNSPECIFIED,
    val birthDate: FlexibleDate? = null,
    val deathDate: FlexibleDate? = null,
    val photoPath: String? = null,
    val notes: String? = null,
    val posX: Float = 0f,
    val posY: Float = 0f,
    val isPinnedPosition: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    val fullName: String
        get() = listOf(firstName.trim(), lastName.trim())
            .filter { it.isNotEmpty() }
            .joinToString(" ")
            .ifEmpty { "Unbekannt" }

    val displayLifeSpan: String
        get() {
            val birth = birthDate?.formatDisplay().orEmpty()
            val death = deathDate?.formatDisplay().orEmpty()
            return when {
                birth.isNotEmpty() && death.isNotEmpty() -> "* $birth  † $death"
                birth.isNotEmpty() -> "* $birth"
                death.isNotEmpty() -> "† $death"
                else -> ""
            }
        }
}

@Entity(
    tableName = "relationships",
    foreignKeys = [
        ForeignKey(
            entity = PersonEntity::class,
            parentColumns = ["id"],
            childColumns = ["fromPersonId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = PersonEntity::class,
            parentColumns = ["id"],
            childColumns = ["toPersonId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["fromPersonId"]),
        Index(value = ["toPersonId"])
    ]
)
@Serializable
data class RelationshipEntity(
    @PrimaryKey
    val id: String = UUID.randomUUID().toString(),
    val fromPersonId: String,
    val toPersonId: String,
    val type: RelationshipType,
    val subType: String? = null,
    val customLabel: String? = null,
    val startDate: FlexibleDate? = null,
    val endDate: FlexibleDate? = null,
    val createdAt: Long = System.currentTimeMillis()
)
