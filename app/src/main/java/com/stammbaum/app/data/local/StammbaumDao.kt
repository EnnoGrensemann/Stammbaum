package com.stammbaum.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.TypeConverter
import androidx.room.Update
import com.stammbaum.app.data.model.FlexibleDate
import com.stammbaum.app.data.model.Gender
import com.stammbaum.app.data.model.RelationshipType
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class StammbaumConverters {
    private val json = Json { ignoreUnknownKeys = true }

    @TypeConverter
    fun fromGender(gender: Gender): String = gender.name

    @TypeConverter
    fun toGender(value: String): Gender =
        Gender.entries.firstOrNull { it.name == value } ?: Gender.UNSPECIFIED

    @TypeConverter
    fun fromRelationshipType(type: RelationshipType): String = type.name

    @TypeConverter
    fun toRelationshipType(value: String): RelationshipType =
        RelationshipType.entries.firstOrNull { it.name == value } ?: RelationshipType.EXTENDED

    @TypeConverter
    fun fromFlexibleDate(date: FlexibleDate?): String? =
        date?.let { json.encodeToString(it) }

    @TypeConverter
    fun toFlexibleDate(value: String?): FlexibleDate? =
        value?.let { runCatching { json.decodeFromString<FlexibleDate>(it) }.getOrNull() }
}

@Dao
interface StammbaumDao {
    @Query("SELECT * FROM persons ORDER BY createdAt ASC")
    fun observeAllPersons(): Flow<List<PersonEntity>>

    @Query("SELECT * FROM relationships ORDER BY createdAt ASC")
    fun observeAllRelationships(): Flow<List<RelationshipEntity>>

    @Query("SELECT * FROM persons")
    suspend fun getAllPersonsOnce(): List<PersonEntity>

    @Query("SELECT * FROM relationships")
    suspend fun getAllRelationshipsOnce(): List<RelationshipEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPerson(person: PersonEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPersons(persons: List<PersonEntity>)

    @Update
    suspend fun updatePerson(person: PersonEntity)

    @Update
    suspend fun updatePersons(persons: List<PersonEntity>)

    @Query("DELETE FROM persons WHERE id = :personId")
    suspend fun deletePersonById(personId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRelationship(relationship: RelationshipEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRelationships(relationships: List<RelationshipEntity>)

    @Query("DELETE FROM relationships WHERE id = :relationshipId")
    suspend fun deleteRelationshipById(relationshipId: String)

    @Query("DELETE FROM relationships")
    suspend fun deleteAllRelationships()

    @Query("DELETE FROM persons")
    suspend fun deleteAllPersons()

    @Transaction
    suspend fun replaceAllData(
        persons: List<PersonEntity>,
        relationships: List<RelationshipEntity>
    ) {
        deleteAllRelationships()
        deleteAllPersons()
        insertPersons(persons)
        insertRelationships(relationships)
    }
}
