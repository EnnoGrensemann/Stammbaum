package com.stammbaum.app.data.cloud

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.stammbaum.app.data.local.PersonEntity
import com.stammbaum.app.data.local.RelationshipEntity
import com.stammbaum.app.data.local.StammbaumDao
import com.stammbaum.app.data.model.FlexibleDate
import com.stammbaum.app.data.model.Gender
import com.stammbaum.app.data.model.RelationshipType
import com.stammbaum.app.data.repository.ImageStorageManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.io.ByteArrayOutputStream
import java.io.File

data class CloudSyncState(
    val isSignedIn: Boolean = false,
    val email: String? = null,
    val isSyncing: Boolean = false,
    val lastSyncMessage: String? = null,
    val webAppUrl: String = CloudSyncManager.WEB_APP_URL
)

class CloudSyncManager(
    private val context: Context,
    private val dao: StammbaumDao,
    private val imageStorage: ImageStorageManager
) {
    companion object {
        const val PROJECT_ID = "commanding-tome-13x0l"
        const val APP_ID = "1:1064623728068:web:a2a06711dd9b0a0e7a7091"
        const val API_KEY = "AIzaSyDx59a_NQUJ-QiOtBZWVpDx1e1jex3XL3M"
        const val SENDER_ID = "1064623728068"
        const val DATABASE_ID = "stammbaum-db"
        const val WEB_APP_URL = "https://stammbaum-web-1064623728068.europe-west2.run.app"
    }

    private val syncExceptionHandler = kotlinx.coroutines.CoroutineExceptionHandler { _, throwable ->
        _state.value = _state.value.copy(
            isSyncing = false,
            lastSyncMessage = "Sync-Fehler: ${throwable.localizedMessage ?: "Unbekannt"}"
        )
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + syncExceptionHandler)
    private val _state = MutableStateFlow(CloudSyncState())
    val state: StateFlow<CloudSyncState> = _state.asStateFlow()

    private val firebaseApp: FirebaseApp by lazy {
        FirebaseApp.getApps(context).firstOrNull()
            ?: FirebaseApp.initializeApp(
                context,
                FirebaseOptions.Builder()
                    .setProjectId(PROJECT_ID)
                    .setApplicationId(APP_ID)
                    .setApiKey(API_KEY)
                    .setGcmSenderId(SENDER_ID)
                    .setStorageBucket("$PROJECT_ID.firebasestorage.app")
                    .build()
            )
    }

    private val auth: FirebaseAuth by lazy { FirebaseAuth.getInstance(firebaseApp) }
    private val db: FirebaseFirestore by lazy { FirebaseFirestore.getInstance(firebaseApp, DATABASE_ID) }

    private var personsListener: ListenerRegistration? = null
    private var relsListener: ListenerRegistration? = null
    private var portraitsListener: ListenerRegistration? = null
    private var manualOrderListener: ListenerRegistration? = null
    private var latestRemoteRels: List<RelationshipEntity> = emptyList()

    private val _manualOrder = MutableStateFlow(com.stammbaum.app.domain.AutoLayoutEngine.ManualLayoutOrder())
    val manualOrder: StateFlow<com.stammbaum.app.domain.AutoLayoutEngine.ManualLayoutOrder> = _manualOrder.asStateFlow()

    init {
        runCatching {
            auth.addAuthStateListener { firebaseAuth ->
                val u = firebaseAuth.currentUser
                if (u != null) {
                    _state.value = _state.value.copy(
                        isSignedIn = true,
                        email = u.email,
                        lastSyncMessage = null
                    )
                    startRealtimeSync()
                } else {
                    stopListeners()
                    _state.value = CloudSyncState(isSignedIn = false, email = null)
                }
            }
        }
    }

    fun signIn(activity: Activity, onResult: (Result<String>) -> Unit) {
        try {
            val authUrl = "$WEB_APP_URL/?android_auth=1"
            activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(authUrl)))
        } catch (e: Exception) {
            _state.value = _state.value.copy(lastSyncMessage = "Browser konnte nicht geöffnet werden: ${e.message}")
            onResult(Result.failure(e))
        }
    }

    fun completeSignInWithIdToken(idToken: String, onResult: (Result<String>) -> Unit) {
        val credential = GoogleAuthProvider.getCredential(idToken, null)
        auth.signInWithCredential(credential)
            .addOnSuccessListener { res ->
                val email = res.user?.email ?: ""
                onResult(Result.success(email))
            }
            .addOnFailureListener { e ->
                _state.value = _state.value.copy(lastSyncMessage = "Anmeldung fehlgeschlagen: ${e.message}")
                onResult(Result.failure(e))
            }
    }

    fun signOut() {
        stopListeners()
        auth.signOut()
    }

    fun syncNow() {
        if (auth.currentUser == null) return
        scope.launch {
            uploadLocalMissingAndNewer()
        }
    }

    private fun startRealtimeSync() {
        stopListeners()
        scope.launch {
            uploadLocalMissingAndNewer()
        }

        personsListener = db.collection("persons").addSnapshotListener { snap, err ->
            if (err != null || snap == null) return@addSnapshotListener
            scope.launch {
                try {
                    val localMap = dao.getAllPersonsOnce().associateBy { it.id }
                    for (doc in snap.documents) {
                        val data = doc.data ?: continue
                        val remote = mapToPerson(data) ?: continue
                        val local = localMap[remote.id]
                        if (local == null || remote.updatedAt > local.updatedAt) {
                            dao.insertPerson(
                                remote.copy(
                                    photoPath = local?.photoPath,
                                    posX = local?.posX ?: 0f,
                                    posY = local?.posY ?: 0f,
                                    isPinnedPosition = local?.isPinnedPosition ?: false
                                )
                            )
                        }
                    }
                    // Retry any pending relationships whose persons just arrived
                    insertReadyRelationships(latestRemoteRels)
                } catch (e: Exception) {
                    _state.value = _state.value.copy(lastSyncMessage = "Sync-Hinweis: ${e.localizedMessage}")
                }
            }
        }

        relsListener = db.collection("relationships").addSnapshotListener { snap, err ->
            if (err != null || snap == null) return@addSnapshotListener
            scope.launch {
                try {
                    val remotes = snap.documents.mapNotNull { doc ->
                        doc.data?.let { mapToRelationship(it) }
                    }
                    latestRemoteRels = remotes
                    insertReadyRelationships(remotes)
                } catch (e: Exception) {
                    _state.value = _state.value.copy(lastSyncMessage = "Sync-Hinweis: ${e.localizedMessage}")
                }
            }
        }

        portraitsListener = db.collection("portraits").addSnapshotListener { snap, err ->
            if (err != null || snap == null) return@addSnapshotListener
            scope.launch {
                try {
                    for (doc in snap.documents) {
                        val personId = doc.getString("personId") ?: continue
                        val dataUrl = doc.getString("dataUrl") ?: continue
                        val base64 = dataUrl.substringAfter("base64,", "")
                        if (base64.isEmpty()) continue
                        val local = dao.getAllPersonsOnce().firstOrNull { it.id == personId } ?: continue
                        if (local.photoPath == null) {
                            runCatching {
                                val bytes = Base64.decode(base64, Base64.DEFAULT)
                                val fileName = "cloud_${personId}.jpg"
                                imageStorage.saveRawImageBytes(bytes, fileName)
                                dao.insertPerson(local.copy(photoPath = fileName))
                            }
                        }
                    }
                } catch (_: Exception) {
                }
            }
        }

        manualOrderListener = db.collection("treeConfig").document("manualOrder")
            .addSnapshotListener { snap, err ->
                if (err != null || snap == null || !snap.exists()) return@addSnapshotListener
                val rawSiblings = snap.get("siblingRank") as? Map<*, *>
                val siblingRank = mutableMapOf<String, Int>()
                rawSiblings?.forEach { (k, v) ->
                    val key = k as? String ?: return@forEach
                    val num = (v as? Number)?.toInt() ?: return@forEach
                    siblingRank[key] = num
                }
                val rawCouples = snap.get("coupleOrder") as? Map<*, *>
                val coupleOrder = mutableMapOf<String, Pair<String, String>>()
                rawCouples?.forEach { (k, v) ->
                    val key = k as? String ?: return@forEach
                    val list = v as? List<*> ?: return@forEach
                    if (list.size >= 2) {
                        val a = list[0] as? String ?: return@forEach
                        val b = list[1] as? String ?: return@forEach
                        coupleOrder[key] = a to b
                    }
                }
                _manualOrder.value = com.stammbaum.app.domain.AutoLayoutEngine.ManualLayoutOrder(
                    siblingRank = siblingRank,
                    coupleOrder = coupleOrder
                )
            }
    }

    private suspend fun insertReadyRelationships(remotes: List<RelationshipEntity>) {
        if (remotes.isEmpty()) return
        val personIds = dao.getAllPersonsOnce().map { it.id }.toSet()
        val localRelIds = dao.getAllRelationshipsOnce().map { it.id }.toSet()
        for (remote in remotes) {
            if (remote.id !in localRelIds &&
                remote.fromPersonId != remote.toPersonId &&
                remote.fromPersonId in personIds &&
                remote.toPersonId in personIds
            ) {
                runCatching { dao.insertRelationship(remote) }
            }
        }
    }

    private fun stopListeners() {
        personsListener?.remove(); personsListener = null
        relsListener?.remove(); relsListener = null
        portraitsListener?.remove(); portraitsListener = null
        manualOrderListener?.remove(); manualOrderListener = null
    }

    private suspend fun uploadLocalMissingAndNewer() {
        val uid = auth.currentUser?.uid ?: return
        _state.value = _state.value.copy(isSyncing = true)
        try {
            val remotePersons = db.collection("persons").get().await().documents
                .associate { it.id to ((it.getLong("updatedAt")) ?: 0L) }
            val localPersons = dao.getAllPersonsOnce()
            for (p in localPersons) {
                val remoteUpdated = remotePersons[p.id]
                if (remoteUpdated == null || p.updatedAt > remoteUpdated) {
                    db.collection("persons").document(p.id).set(personToMap(p, uid)).await()
                }
                if (p.photoPath != null) {
                    val file = imageStorage.getPortraitFile(p.photoPath)
                    if (file != null && file.exists()) {
                        val portraitDoc = db.collection("portraits").document(p.id).get().await()
                        if (!portraitDoc.exists()) {
                            encodePortraitDataUrl(file)?.let { dataUrl ->
                                db.collection("portraits").document(p.id).set(
                                    mapOf(
                                        "personId" to p.id,
                                        "dataUrl" to dataUrl,
                                        "updatedAt" to p.updatedAt,
                                        "updatedByUid" to uid
                                    )
                                ).await()
                            }
                        }
                    }
                }
            }

            val remoteRelIds = db.collection("relationships").get().await().documents.map { it.id }.toSet()
            for (r in dao.getAllRelationshipsOnce()) {
                if (r.id !in remoteRelIds) {
                    db.collection("relationships").document(r.id).set(relationshipToMap(r, uid)).await()
                }
            }
            _state.value = _state.value.copy(isSyncing = false, lastSyncMessage = "Synchronisiert")
        } catch (e: Exception) {
            _state.value = _state.value.copy(isSyncing = false, lastSyncMessage = "Sync-Hinweis: ${e.localizedMessage}")
        }
    }

    fun pushPersonAsync(person: PersonEntity) {
        val uid = auth.currentUser?.uid ?: return
        scope.launch {
            runCatching {
                db.collection("persons").document(person.id).set(personToMap(person, uid)).await()
                val file = imageStorage.getPortraitFile(person.photoPath)
                if (file != null && file.exists()) {
                    encodePortraitDataUrl(file)?.let { dataUrl ->
                        db.collection("portraits").document(person.id).set(
                            mapOf(
                                "personId" to person.id,
                                "dataUrl" to dataUrl,
                                "updatedAt" to person.updatedAt,
                                "updatedByUid" to uid
                            )
                        ).await()
                    }
                } else if (person.photoPath == null) {
                    db.collection("portraits").document(person.id).delete().await()
                }
            }
        }
    }

    fun deletePersonAsync(personId: String) {
        if (auth.currentUser == null) return
        scope.launch {
            runCatching {
                db.collection("portraits").document(personId).delete().await()
                db.collection("persons").document(personId).delete().await()
            }
        }
    }

    fun pushRelationshipAsync(rel: RelationshipEntity) {
        val uid = auth.currentUser?.uid ?: return
        scope.launch {
            runCatching {
                db.collection("relationships").document(rel.id).set(relationshipToMap(rel, uid)).await()
            }
        }
    }

    fun deleteRelationshipAsync(relId: String) {
        if (auth.currentUser == null) return
        scope.launch {
            runCatching {
                db.collection("relationships").document(relId).delete().await()
            }
        }
    }

    private fun personToMap(p: PersonEntity, uid: String): Map<String, Any?> = mapOf(
        "id" to p.id,
        "firstName" to p.firstName,
        "lastName" to p.lastName,
        "birthName" to p.birthName,
        "gender" to p.gender.name,
        "birthDate" to dateToMap(p.birthDate),
        "deathDate" to dateToMap(p.deathDate),
        "notes" to p.notes,
        "hasPhoto" to (p.photoPath != null),
        "updatedAt" to p.updatedAt,
        "updatedByUid" to uid
    )

    private fun relationshipToMap(r: RelationshipEntity, uid: String): Map<String, Any?> = mapOf(
        "id" to r.id,
        "fromPersonId" to r.fromPersonId,
        "toPersonId" to r.toPersonId,
        "type" to r.type.name,
        "subType" to r.subType,
        "customLabel" to r.customLabel,
        "startDate" to dateToMap(r.startDate),
        "endDate" to dateToMap(r.endDate),
        "createdAt" to r.createdAt,
        "updatedByUid" to uid
    )

    private fun dateToMap(d: FlexibleDate?): Map<String, Any?>? {
        if (d == null || d.isEmpty) return null
        return mapOf(
            "day" to d.day,
            "month" to d.month,
            "year" to d.year,
            "isApproximate" to d.isApproximate
        )
    }

    @Suppress("UNCHECKED_CAST")
    private fun mapToDate(raw: Any?): FlexibleDate? {
        val m = raw as? Map<String, Any?> ?: return null
        return FlexibleDate(
            day = (m["day"] as? Number)?.toInt(),
            month = (m["month"] as? Number)?.toInt(),
            year = (m["year"] as? Number)?.toInt(),
            isApproximate = (m["isApproximate"] as? Boolean) ?: false
        )
    }

    private fun mapToPerson(m: Map<String, Any?>): PersonEntity? {
        val id = m["id"] as? String ?: return null
        val firstName = m["firstName"] as? String ?: return null
        val lastName = m["lastName"] as? String ?: ""
        val genderStr = m["gender"] as? String ?: Gender.UNSPECIFIED.name
        val gender = Gender.entries.firstOrNull { it.name == genderStr } ?: Gender.UNSPECIFIED
        return PersonEntity(
            id = id,
            firstName = firstName,
            lastName = lastName,
            birthName = m["birthName"] as? String,
            gender = gender,
            birthDate = mapToDate(m["birthDate"]),
            deathDate = mapToDate(m["deathDate"]),
            notes = m["notes"] as? String,
            updatedAt = (m["updatedAt"] as? Number)?.toLong() ?: System.currentTimeMillis()
        )
    }

    private fun mapToRelationship(m: Map<String, Any?>): RelationshipEntity? {
        val id = m["id"] as? String ?: return null
        val fromId = m["fromPersonId"] as? String ?: return null
        val toId = m["toPersonId"] as? String ?: return null
        val typeStr = m["type"] as? String ?: return null
        val type = RelationshipType.entries.firstOrNull { it.name == typeStr } ?: return null
        return RelationshipEntity(
            id = id,
            fromPersonId = fromId,
            toPersonId = toId,
            type = type,
            subType = m["subType"] as? String,
            customLabel = m["customLabel"] as? String,
            startDate = mapToDate(m["startDate"]),
            endDate = mapToDate(m["endDate"]),
            createdAt = (m["createdAt"] as? Number)?.toLong() ?: System.currentTimeMillis()
        )
    }

    private fun encodePortraitDataUrl(file: File): String? {
        return runCatching {
            val orig = BitmapFactory.decodeFile(file.absolutePath) ?: return null
            val scaled = Bitmap.createScaledBitmap(orig, 256, 256, true)
            val baos = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 82, baos)
            if (scaled != orig) scaled.recycle()
            orig.recycle()
            "data:image/jpeg;base64," + Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
        }.getOrNull()
    }

    suspend fun saveManualOrder(order: com.stammbaum.app.domain.AutoLayoutEngine.ManualLayoutOrder) {
        _manualOrder.value = order
        val uid = auth.currentUser?.uid ?: return
        runCatching {
            db.collection("treeConfig").document("manualOrder").set(
                mapOf(
                    "siblingRank" to order.siblingRank,
                    "coupleOrder" to order.coupleOrder.mapValues { listOf(it.value.first, it.value.second) },
                    "updatedAt" to System.currentTimeMillis(),
                    "updatedByUid" to uid
                )
            ).await()
        }
    }
}
