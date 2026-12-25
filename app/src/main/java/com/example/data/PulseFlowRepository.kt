package com.example.data

import android.content.Context
import com.example.R
import com.example.core.OperationType
import com.example.core.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

private val DEFAULT_APP_LINKS = listOf(
    Triple("facebook", "Facebook", Pair("com.facebook.katana", AppCategory.SOCIAL)),
    Triple("messenger", "Messenger", Pair("com.facebook.orca", AppCategory.MESSAGING)),
    Triple("messages", "Messages", Pair("com.google.android.apps.messaging", AppCategory.MESSAGING)),
    Triple("whatsapp", "WhatsApp", Pair("com.whatsapp", AppCategory.MESSAGING)),
    Triple("instagram", "Instagram", Pair("com.instagram.android", AppCategory.SOCIAL)),
    Triple("gmail", "Gmail", Pair("com.google.android.gm", AppCategory.PRODUCTIVITY)),
    Triple("calendar", "Calendar", Pair("com.google.android.calendar", AppCategory.PRODUCTIVITY)),
    Triple("youtube", "YouTube", Pair("com.google.android.youtube", AppCategory.MEDIA)),
    Triple("maps", "Maps", Pair("com.google.android.apps.maps", AppCategory.OTHER)),
)

class PulseFlowRepository(private val db: FirebaseFirestore) {

    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val auth = Firebase.auth

    private fun requireUserId(): String =
        auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Please sign in with Google to sync PulseFlow.")

    private fun sanitizeId(raw: String): String =
        raw.lowercase().replace(Regex("[^a-z0-9_\\-]"), "_").take(100).ifBlank { "app_item" }

    private fun <T> observeCollection(
        uid: String,
        path: String,
        query: Query,
        mapper: (List<DocumentSnapshot>) -> T,
    ): Flow<T> = flow {
        emitAll(
            query.snapshots()
                .map { snapshot -> mapper(snapshot.documents) }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    val toLog = fsErr ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeTasks(uid: String): Flow<List<TaskItem>> {
        val path = "users/$uid/tasks"
        val query = db.collection("users").document(uid).collection("tasks")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(100)
        return observeCollection(uid, path, query) { docs ->
            docs.mapNotNull { it.toObject(TaskItem::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
        }
    }

    fun observeAppLinks(uid: String): Flow<List<AppLinkRule>> {
        val path = "users/$uid/appLinks"
        val query = db.collection("users").document(uid).collection("appLinks")
            .limit(50)
        return observeCollection(uid, path, query) { docs ->
            docs.mapNotNull { it.toObject(AppLinkRule::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .sortedBy { it.appName.lowercase() }
        }
    }

    fun observeConversations(uid: String): Flow<List<ConversationEntry>> {
        val path = "users/$uid/conversations"
        val query = db.collection("users").document(uid).collection("conversations")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(60)
        return observeCollection(uid, path, query) { docs ->
            docs.mapNotNull { it.toObject(ConversationEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .reversed()
        }
    }

    fun observePreferences(uid: String): Flow<UserPreferences> = flow {
        val path = "users/$uid/settings/prefs"
        emitAll(
            db.collection("users").document(uid).collection("settings").document("prefs")
                .snapshots()
                .map { doc ->
                    doc.toObject(UserPreferences::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        ?: UserPreferences(userId = uid)
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    val toLog = fsErr ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun ensureDefaultsInitialized(uid: String): Result<Unit> {
        val basePath = "users/$uid"
        return try {
            val prefsRef = db.collection("users").document(uid).collection("settings").document("prefs")
            val prefsSnap = prefsRef.get().await()
            if (!prefsSnap.exists()) {
                val prefsPayload = mapOf(
                    "userId" to uid,
                    "proactiveVoiceEnabled" to true,
                    "handsFreeListenEnabled" to false,
                    "proactiveIntervalSec" to 90,
                    "autoUsageAnalysisEnabled" to true,
                    "voicePersona" to VoicePersona.WARM.name,
                    "speechRate" to 1.0,
                    "gestureSensitivity" to 1.0,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                prefsRef.set(prefsPayload).await()
            }

            val linksCol = db.collection("users").document(uid).collection("appLinks")
            val existingLinks = linksCol.limit(1).get().await()
            if (existingLinks.isEmpty) {
                val batch = db.batch()
                DEFAULT_APP_LINKS.forEach { (id, appName, meta) ->
                    val (pkg, category) = meta
                    val isPrimary = id in setOf("facebook", "messenger", "messages", "whatsapp")
                    val docRef = linksCol.document(id)
                    batch.set(
                        docRef,
                        mapOf(
                            "userId" to uid,
                            "appName" to appName,
                            "packageName" to pkg,
                            "category" to category.name,
                            "autoSuggestTasks" to isPrimary,
                            "readSharedMessages" to isPrimary,
                            "usageTrackingEnabled" to true,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    )
                }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, basePath)
            Result.failure(e)
        }
    }

    suspend fun createTask(
        title: String,
        description: String = "",
        origin: TaskOrigin = TaskOrigin.MANUAL,
        gestureType: GestureType = GestureType.random(),
        usageTriggerApp: String = "",
        usageTriggerLabel: String = "",
        sourceAppName: String = "",
        linkedMessageSnippet: String = "",
        xpValue: Int = 30,
    ): Result<String> {
        var path = "users/unauthenticated/tasks"
        return try {
            val uid = requireUserId()
            val cleanTitle = title.trim().take(120)
            require(cleanTitle.isNotEmpty()) { "Task title cannot be empty." }
            val ref = db.collection("users").document(uid).collection("tasks").document()
            path = ref.path
            val payload = mapOf(
                "userId" to uid,
                "title" to cleanTitle,
                "description" to description.trim().take(500),
                "status" to TaskStatus.PENDING.name,
                "origin" to origin.name,
                "gestureType" to gestureType.name,
                "usageTriggerApp" to usageTriggerApp.trim().take(100),
                "usageTriggerLabel" to usageTriggerLabel.trim().take(60),
                "sourceAppName" to sourceAppName.trim().take(60),
                "linkedMessageSnippet" to linkedMessageSnippet.trim().take(400),
                "xpValue" to xpValue.coerceIn(1, 500),
                "completedBy" to CompletionSource.NONE.name,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            ref.set(payload).await()
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateTaskStatus(
        taskId: String,
        status: TaskStatus,
        completedBy: CompletionSource,
    ): Result<Unit> {
        var path = "users/unauthenticated/tasks/$taskId"
        return try {
            val uid = requireUserId()
            require(taskId.isNotBlank()) { "Task ID is blank." }
            val ref = db.collection("users").document(uid).collection("tasks").document(taskId)
            path = ref.path
            ref.update(
                mapOf(
                    "status" to status.name,
                    "completedBy" to completedBy.name,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateTaskDetails(
        taskId: String,
        title: String,
        description: String,
        gestureType: GestureType,
        xpValue: Int,
    ): Result<Unit> {
        var path = "users/unauthenticated/tasks/$taskId"
        return try {
            val uid = requireUserId()
            val cleanTitle = title.trim().take(120)
            require(cleanTitle.isNotEmpty()) { "Task title cannot be empty." }
            val ref = db.collection("users").document(uid).collection("tasks").document(taskId)
            path = ref.path
            ref.update(
                mapOf(
                    "title" to cleanTitle,
                    "description" to description.trim().take(500),
                    "gestureType" to gestureType.name,
                    "xpValue" to xpValue.coerceIn(1, 500),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteTask(taskId: String): Result<Unit> {
        var path = "users/unauthenticated/tasks/$taskId"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid).collection("tasks").document(taskId)
            path = ref.path
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun upsertAppLink(
        appName: String,
        packageName: String,
        category: AppCategory,
        autoSuggestTasks: Boolean = true,
        readSharedMessages: Boolean = true,
        usageTrackingEnabled: Boolean = true,
    ): Result<Unit> {
        var path = "users/unauthenticated/appLinks"
        return try {
            val uid = requireUserId()
            val cleanName = appName.trim().take(60)
            val cleanPkg = packageName.trim().take(160)
            require(cleanName.isNotEmpty() && cleanPkg.isNotEmpty()) { "App name and package are required." }
            val docId = sanitizeId(cleanName)
            val ref = db.collection("users").document(uid).collection("appLinks").document(docId)
            path = ref.path
            val snap = ref.get().await()
            if (snap.exists()) {
                ref.update(
                    mapOf(
                        "appName" to cleanName,
                        "category" to category.name,
                        "autoSuggestTasks" to autoSuggestTasks,
                        "readSharedMessages" to readSharedMessages,
                        "usageTrackingEnabled" to usageTrackingEnabled,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            } else {
                ref.set(
                    mapOf(
                        "userId" to uid,
                        "appName" to cleanName,
                        "packageName" to cleanPkg,
                        "category" to category.name,
                        "autoSuggestTasks" to autoSuggestTasks,
                        "readSharedMessages" to readSharedMessages,
                        "usageTrackingEnabled" to usageTrackingEnabled,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun updateAppLinkToggles(
        appId: String,
        autoSuggestTasks: Boolean,
        readSharedMessages: Boolean,
        usageTrackingEnabled: Boolean,
    ): Result<Unit> {
        var path = "users/unauthenticated/appLinks/$appId"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid).collection("appLinks").document(appId)
            path = ref.path
            ref.update(
                mapOf(
                    "autoSuggestTasks" to autoSuggestTasks,
                    "readSharedMessages" to readSharedMessages,
                    "usageTrackingEnabled" to usageTrackingEnabled,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteAppLink(appId: String): Result<Unit> {
        var path = "users/unauthenticated/appLinks/$appId"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid).collection("appLinks").document(appId)
            path = ref.path
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun logConversation(
        role: ConversationRole,
        text: String,
        suggestedTaskTitle: String = "",
        sourceApp: String = "",
        spoken: Boolean = false,
    ): Result<String> {
        var path = "users/unauthenticated/conversations"
        return try {
            val uid = requireUserId()
            val cleanText = text.trim().take(1500)
            require(cleanText.isNotEmpty()) { "Message text cannot be empty." }
            val ref = db.collection("users").document(uid).collection("conversations").document()
            path = ref.path
            ref.set(
                mapOf(
                    "userId" to uid,
                    "role" to role.name,
                    "text" to cleanText,
                    "suggestedTaskTitle" to suggestedTaskTitle.trim().take(120),
                    "sourceApp" to sourceApp.trim().take(60),
                    "spoken" to spoken,
                    "createdAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun markConversationSpoken(entryId: String): Result<Unit> {
        var path = "users/unauthenticated/conversations/$entryId"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid).collection("conversations").document(entryId)
            path = ref.path
            ref.update(mapOf("spoken" to true)).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updatePreferences(prefs: UserPreferences): Result<Unit> {
        var path = "users/unauthenticated/settings/prefs"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid).collection("settings").document("prefs")
            path = ref.path
            val snap = ref.get().await()
            if (snap.exists()) {
                ref.update(
                    mapOf(
                        "proactiveVoiceEnabled" to prefs.proactiveVoiceEnabled,
                        "handsFreeListenEnabled" to prefs.handsFreeListenEnabled,
                        "proactiveIntervalSec" to prefs.proactiveIntervalSec.coerceIn(20, 600),
                        "autoUsageAnalysisEnabled" to prefs.autoUsageAnalysisEnabled,
                        "voicePersona" to prefs.parsedPersona.name,
                        "speechRate" to prefs.speechRate.coerceIn(0.6, 1.6),
                        "gestureSensitivity" to prefs.gestureSensitivity.coerceIn(0.5, 2.0),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            } else {
                ref.set(
                    mapOf(
                        "userId" to uid,
                        "proactiveVoiceEnabled" to prefs.proactiveVoiceEnabled,
                        "handsFreeListenEnabled" to prefs.handsFreeListenEnabled,
                        "proactiveIntervalSec" to prefs.proactiveIntervalSec.coerceIn(20, 600),
                        "autoUsageAnalysisEnabled" to prefs.autoUsageAnalysisEnabled,
                        "voicePersona" to prefs.parsedPersona.name,
                        "speechRate" to prefs.speechRate.coerceIn(0.6, 1.6),
                        "gestureSensitivity" to prefs.gestureSensitivity.coerceIn(0.5, 2.0),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun saveUsageSnapshot(report: LiveUsageReport): Result<Unit> {
        var path = "users/unauthenticated/usageSnapshots"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid).collection("usageSnapshots").document()
            path = ref.path
            ref.set(
                mapOf(
                    "userId" to uid,
                    "totalMinutesToday" to report.totalMinutesToday.coerceIn(0, 1440),
                    "topAppsSummary" to report.summaryText.take(500),
                    "source" to if (report.hasUsagePermission) UsageSource.USAGE_STATS.name else UsageSource.IN_APP_ACTIVITY.name,
                    "createdAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }
}
