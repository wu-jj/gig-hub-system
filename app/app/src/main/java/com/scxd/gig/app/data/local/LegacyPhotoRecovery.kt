package com.scxd.gig.app.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore

private val Context.recoveryDataStore by preferencesDataStore(name = "gig_photo_recovery")

/** 先持久化目标，再复制记录。即使复制与清理之间中断，同一照片只能在原确认地址恢复。 */
class LegacyPhotoRecovery internal constructor(private val dataStore: DataStore<Preferences>) {
    constructor(context: Context) : this(context.recoveryDataStore)

    suspend fun reserve(clientRecordId: String, baseUrl: String): Boolean {
        val key = stringPreferencesKey(clientRecordId)
        val bindings = dataStore.edit { saved ->
            if (saved[key] == null) saved[key] = baseUrl
        }
        return bindings[key] == baseUrl
    }
}
