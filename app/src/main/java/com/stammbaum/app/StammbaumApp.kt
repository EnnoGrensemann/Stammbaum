package com.stammbaum.app

import android.app.Application
import com.stammbaum.app.data.cloud.CloudSyncManager
import com.stammbaum.app.data.local.StammbaumDatabase
import com.stammbaum.app.data.local.ThemePreferences
import com.stammbaum.app.data.repository.ImageStorageManager
import com.stammbaum.app.data.repository.StammbaumRepository

class StammbaumApp : Application() {
    val database: StammbaumDatabase by lazy { StammbaumDatabase.getInstance(this) }
    val imageStorage: ImageStorageManager by lazy { ImageStorageManager(this) }
    val cloudSyncManager: CloudSyncManager by lazy {
        CloudSyncManager(this, database.stammbaumDao(), imageStorage)
    }
    val repository: StammbaumRepository by lazy {
        StammbaumRepository(database.stammbaumDao(), imageStorage, cloudSyncManager)
    }
    val themePreferences: ThemePreferences by lazy { ThemePreferences(this) }
}
