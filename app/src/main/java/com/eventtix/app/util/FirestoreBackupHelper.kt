package com.eventtix.app.util

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.google.android.gms.tasks.Tasks
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.QuerySnapshot
import com.google.gson.GsonBuilder
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object FirestoreBackupHelper {

    private val COLLECTIONS = listOf(
        "users",
        "events",
        "orders",
        "reviews",
        "waitlist_notifications"
    )

    data class BackupResult(
        val fileName: String,
        val locationDescription: String,
        val totalDocuments: Int,
        val countsByCollection: Map<String, Int>
    )

    fun exportAllCollectionsToJson(
        context: Context,
        db: FirebaseFirestore,
        exportedByEmail: String,
        onSuccess: (BackupResult) -> Unit,
        onError: (Exception) -> Unit
    ) {
        val tasks = COLLECTIONS.map { name -> db.collection(name).get() }

        Tasks.whenAllSuccess<QuerySnapshot>(tasks)
            .addOnSuccessListener { snapshots ->
                try {
                    val collectionsMap = linkedMapOf<String, Map<String, Any?>>()
                    val countsMap = linkedMapOf<String, Int>()
                    var totalDocs = 0

                    COLLECTIONS.forEachIndexed { index, collectionName ->
                        val snapshot = snapshots[index]
                        val docsMap = linkedMapOf<String, Any?>()
                        for (doc in snapshot.documents) {
                            docsMap[doc.id] = sanitizeValue(doc.data ?: emptyMap<String, Any?>())
                        }
                        collectionsMap[collectionName] = docsMap
                        countsMap[collectionName] = docsMap.size
                        totalDocs += docsMap.size
                    }

                    val isoFormatter = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
                    val rootPayload = linkedMapOf<String, Any?>(
                        "project" to "EventTix",
                        "databaseType" to "Cloud Firestore",
                        "exportedAt" to isoFormatter.format(Date()),
                        "exportedBy" to exportedByEmail,
                        "totalDocuments" to totalDocs,
                        "documentCounts" to countsMap,
                        "collections" to collectionsMap
                    )

                    val gson = GsonBuilder()
                        .setPrettyPrinting()
                        .serializeNulls()
                        .create()
                    val jsonString = gson.toJson(rootPayload)

                    val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
                    val fileName = "EventTix_Firestore_Backup_$stamp.json"
                    val locationDesc = saveJsonToDownloads(context, fileName, jsonString)

                    onSuccess(
                        BackupResult(
                            fileName = fileName,
                            locationDescription = locationDesc,
                            totalDocuments = totalDocs,
                            countsByCollection = countsMap
                        )
                    )
                } catch (e: Exception) {
                    onError(e)
                }
            }
            .addOnFailureListener { e ->
                onError(e)
            }
    }

    private fun sanitizeValue(value: Any?): Any? = when (value) {
        null -> null
        is Timestamp -> value.toDate().time
        is Map<*, *> -> {
            val clean = linkedMapOf<String, Any?>()
            for ((k, v) in value) {
                if (k != null) clean[k.toString()] = sanitizeValue(v)
            }
            clean
        }
        is List<*> -> value.map { sanitizeValue(it) }
        else -> value
    }

    private fun saveJsonToDownloads(context: Context, fileName: String, content: String): String {
        val bytes = content.toByteArray(Charsets.UTF_8)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, "application/json")
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            }
            val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Downloads klasöründe dosya oluşturulamadı.")
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(bytes)
            } ?: throw IllegalStateException("Dosya yazma akışı açılamadı.")
            "Downloads/$fileName"
        } else {
            val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: context.filesDir
            val file = File(dir, fileName)
            file.writeBytes(bytes)
            file.absolutePath
        }
    }
}
