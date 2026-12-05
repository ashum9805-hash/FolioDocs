package com.example.data

import android.content.Context
import com.example.R
import com.example.engine.LocalFileVault
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.PersistentCacheSettings
import com.google.firebase.firestore.firestoreSettings

/**
 * Application-scoped dependency container isolating Firebase, persistence,
 * file-vault, and repository construction from UI and Activity code.
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val auth: FirebaseAuth by lazy { Firebase.auth }

    val firestore: FirebaseFirestore by lazy {
        val databaseId = appContext.getString(R.string.firestore_database_id)
        FirebaseFirestore.getInstance(databaseId).also { instance ->
            try {
                instance.firestoreSettings = firestoreSettings {
                    setLocalCacheSettings(
                        PersistentCacheSettings.newBuilder()
                            .setSizeBytes(100L * 1024L * 1024L)
                            .build()
                    )
                }
            } catch (_: IllegalStateException) {
                // Settings already applied for this Firestore instance
            }
        }
    }

    val fileVault: LocalFileVault by lazy { LocalFileVault(appContext) }

    val networkMonitor: NetworkMonitor by lazy { NetworkMonitor(appContext) }

    val preferencesRepository: PreferencesRepository by lazy { PreferencesRepository(appContext) }

    val guestStore: LocalGuestStore by lazy { LocalGuestStore(appContext, fileVault) }

    val documentRepository: DocumentRepository by lazy {
        DocumentRepository(
            db = firestore,
            fileVault = fileVault,
            networkMonitor = networkMonitor,
            auth = auth
        )
    }
}
