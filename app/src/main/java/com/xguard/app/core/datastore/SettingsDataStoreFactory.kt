package com.xguard.app.core.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.dataStoreFile
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.CoroutineScope

object SettingsDataStoreFactory {
    const val DATA_STORE_FILE_NAME = "xguard_settings.preferences_pb"

    /**
     * Creates a Preferences DataStore backed by Credential-Encrypted app-private storage.
     */
    fun create(
        context: Context,
        scope: CoroutineScope,
    ): DataStore<Preferences> {
        val appContext = context.applicationContext ?: context
        return PreferenceDataStoreFactory.create(
            corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
            scope = scope,
            produceFile = { appContext.dataStoreFile(DATA_STORE_FILE_NAME) },
        )
    }
}
