package com.example.data.remote

import com.example.core.OperationType
import com.example.core.handleFirestoreError
import com.example.data.model.CerebroNode
import com.example.data.model.CommandLog
import com.example.data.model.DroneDossier
import com.example.data.model.SfxEffect
import com.example.data.model.UltronTaskMode
import com.example.data.model.WorkspacePreset
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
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

class FirestoreRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    private fun requireUserId(expectedUid: String? = null): String {
        val uid = auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
        if (expectedUid != null) {
            check(uid == expectedUid) { "Authenticated user mismatch." }
        }
        return uid
    }

    private fun userRoot(uid: String) = db.collection("users").document(uid)

    fun observeCommandLogs(userId: String): Flow<List<CommandLog>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/command_logs"
        emitAll(
            userRoot(uid).collection("command_logs")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(100)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CommandLog::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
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

    suspend fun addCommandLog(
        userId: String,
        role: String,
        mode: String,
        content: String
    ): Result<String> {
        var docPath = "users/$userId/command_logs"
        return try {
            val uid = requireUserId(userId)
            val safeRole = if (role in listOf("USER", "ULTRON", "SYSTEM")) role else "SYSTEM"
            val safeMode = mode.trim().take(40).ifBlank { UltronTaskMode.NEURAL_CORE.id }
            val safeContent = content.trim().take(16000).ifBlank { "(empty)" }
            val docRef = userRoot(uid).collection("command_logs").document()
            docPath = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "role" to safeRole,
                "mode" to safeMode,
                "content" to safeContent,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun clearCommandLogs(userId: String, logIds: List<String>): Result<Unit> {
        val basePath = "users/$userId/command_logs"
        return try {
            val uid = requireUserId(userId)
            val col = userRoot(uid).collection("command_logs")
            logIds.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { id ->
                    if (id.isNotBlank()) {
                        batch.delete(col.document(id))
                    }
                }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, basePath)
            Result.failure(e)
        }
    }

    fun observeWorkspacePresets(userId: String): Flow<List<WorkspacePreset>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/workspace_presets"
        emitAll(
            userRoot(uid).collection("workspace_presets")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        WorkspacePreset::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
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

    suspend fun createWorkspacePreset(
        userId: String,
        name: String,
        accentHex: String,
        sfxPreset: String,
        focusMinutes: Int,
        quickUrls: List<String>,
        active: Boolean = false
    ): Result<String> {
        var docPath = "users/$userId/workspace_presets"
        return try {
            val uid = requireUserId(userId)
            val safeName = name.trim().take(60)
            require(safeName.isNotEmpty()) { "Workspace name is required." }
            val safeHex = accentHex.trim().take(10).ifBlank { "#FF1F43" }
            val safeSfx = sfxPreset.trim().take(40).ifBlank { SfxEffect.CORE_PULSE.id }
            val safeFocus = focusMinutes.coerceIn(1, 240).toLong()
            val safeUrls = quickUrls.map { it.trim().take(500) }.filter { it.isNotEmpty() }.take(10)

            val docRef = userRoot(uid).collection("workspace_presets").document()
            docPath = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "name" to safeName,
                "accentHex" to safeHex,
                "sfxPreset" to safeSfx,
                "focusMinutes" to safeFocus,
                "quickUrls" to safeUrls,
                "active" to active,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun activateWorkspacePreset(
        userId: String,
        targetPresetId: String,
        allPresets: List<WorkspacePreset>
    ): Result<Unit> {
        val basePath = "users/$userId/workspace_presets/$targetPresetId"
        return try {
            val uid = requireUserId(userId)
            val col = userRoot(uid).collection("workspace_presets")
            val batch = db.batch()
            allPresets.forEach { preset ->
                if (preset.id.isNotBlank()) {
                    val shouldBeActive = preset.id == targetPresetId
                    if (preset.active != shouldBeActive) {
                        batch.update(
                            col.document(preset.id),
                            mapOf(
                                "active" to shouldBeActive,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                }
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, basePath)
            Result.failure(e)
        }
    }

    suspend fun deleteWorkspacePreset(userId: String, presetId: String): Result<Unit> {
        val docPath = "users/$userId/workspace_presets/$presetId"
        return try {
            val uid = requireUserId(userId)
            require(presetId.isNotBlank()) { "Preset ID cannot be blank." }
            userRoot(uid).collection("workspace_presets").document(presetId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    fun observeCerebroNodes(userId: String): Flow<List<CerebroNode>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/cerebro_nodes"
        emitAll(
            userRoot(uid).collection("cerebro_nodes")
                .orderBy("importance", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CerebroNode::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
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

    suspend fun createCerebroNode(
        userId: String,
        title: String,
        content: String,
        tags: List<String>,
        importance: Int,
        linkedNodeIds: List<String> = emptyList()
    ): Result<String> {
        var docPath = "users/$userId/cerebro_nodes"
        return try {
            val uid = requireUserId(userId)
            val safeTitle = title.trim().take(120)
            val safeContent = content.trim().take(8000)
            require(safeTitle.isNotEmpty() && safeContent.isNotEmpty()) {
                "Title and content are required."
            }
            val safeTags = tags.map { it.trim().take(40) }.filter { it.isNotEmpty() }.take(10)
            val safeLinks = linkedNodeIds.map { it.trim().take(128) }.filter { it.isNotEmpty() }.distinct().take(25)
            val safeImportance = importance.coerceIn(1, 10).toLong()

            val docRef = userRoot(uid).collection("cerebro_nodes").document()
            docPath = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "title" to safeTitle,
                "content" to safeContent,
                "tags" to safeTags,
                "importance" to safeImportance,
                "linkedNodeIds" to safeLinks,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateCerebroNode(
        userId: String,
        nodeId: String,
        title: String,
        content: String,
        tags: List<String>,
        importance: Int,
        linkedNodeIds: List<String>
    ): Result<Unit> {
        val docPath = "users/$userId/cerebro_nodes/$nodeId"
        return try {
            val uid = requireUserId(userId)
            require(nodeId.isNotBlank()) { "Node ID cannot be blank." }
            val safeTitle = title.trim().take(120)
            val safeContent = content.trim().take(8000)
            require(safeTitle.isNotEmpty() && safeContent.isNotEmpty()) {
                "Title and content are required."
            }
            val safeTags = tags.map { it.trim().take(40) }.filter { it.isNotEmpty() }.take(10)
            val safeLinks = linkedNodeIds.filter { it.isNotBlank() && it != nodeId }.distinct().take(25)
            val safeImportance = importance.coerceIn(1, 10).toLong()

            userRoot(uid).collection("cerebro_nodes").document(nodeId).update(
                mapOf(
                    "title" to safeTitle,
                    "content" to safeContent,
                    "tags" to safeTags,
                    "importance" to safeImportance,
                    "linkedNodeIds" to safeLinks,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteCerebroNode(userId: String, nodeId: String): Result<Unit> {
        val docPath = "users/$userId/cerebro_nodes/$nodeId"
        return try {
            val uid = requireUserId(userId)
            require(nodeId.isNotBlank()) { "Node ID cannot be blank." }
            userRoot(uid).collection("cerebro_nodes").document(nodeId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    fun observeDroneDossiers(userId: String): Flow<List<DroneDossier>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/drone_dossiers"
        emitAll(
            userRoot(uid).collection("drone_dossiers")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(50)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        DroneDossier::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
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

    suspend fun addDroneDossier(
        userId: String,
        targetQuery: String,
        reconSummary: String,
        economicSummary: String,
        architectureSummary: String,
        executiveVerdict: String
    ): Result<String> {
        var docPath = "users/$userId/drone_dossiers"
        return try {
            val uid = requireUserId(userId)
            val docRef = userRoot(uid).collection("drone_dossiers").document()
            docPath = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "targetQuery" to targetQuery.trim().take(300).ifBlank { "Untitled Query" },
                "reconSummary" to reconSummary.trim().take(8000).ifBlank { "No recon data." },
                "economicSummary" to economicSummary.trim().take(8000).ifBlank { "No economic data." },
                "architectureSummary" to architectureSummary.trim().take(8000).ifBlank { "No architecture data." },
                "executiveVerdict" to executiveVerdict.trim().take(4000).ifBlank { "No verdict." },
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteDroneDossier(userId: String, dossierId: String): Result<Unit> {
        val docPath = "users/$userId/drone_dossiers/$dossierId"
        return try {
            val uid = requireUserId(userId)
            require(dossierId.isNotBlank()) { "Dossier ID cannot be blank." }
            userRoot(uid).collection("drone_dossiers").document(dossierId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }
}
