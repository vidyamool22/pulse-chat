package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.OperationType
import com.example.data.handleFirestoreError
import com.example.data.model.CallIceCandidate
import com.example.data.model.CallStatus
import com.example.data.model.CallType
import com.example.data.model.ChecklistEntry
import com.example.data.model.CoupleCall
import com.example.data.model.CoupleEvent
import com.example.data.model.CoupleInvite
import com.example.data.model.CoupleMessage
import com.example.data.model.CoupleMessageType
import com.example.data.model.CoupleSpace
import com.example.data.model.EventCategory
import com.example.data.model.UserProfile
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlin.random.Random

class CoupleRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Please sign in with Google first.")
    }

    private fun generateSixDigitCode(): String =
        Random.nextInt(100000, 1000000).toString()

    // --- User Profile ---

    suspend fun ensureUserProfile(uid: String, defaultName: String): Result<UserProfile> {
        val path = "users/$uid"
        return try {
            val currentUid = requireUserId()
            check(currentUid == uid) { "Session mismatch" }
            val ref = db.collection("users").document(uid)
            val snap = ref.get().await()
            if (snap.exists()) {
                val existing = snap.toObject(
                    UserProfile::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ) ?: UserProfile(id = uid, displayName = defaultName.take(60).ifBlank { "Partner" })
                Result.success(existing)
            } else {
                val safeName = defaultName.trim().take(60).ifBlank { "Partner" }
                val payload = mapOf(
                    "displayName" to safeName,
                    "bio" to "Connected on Pulse Chat",
                    "coupleId" to "",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                ref.set(payload).await()
                Result.success(
                    UserProfile(
                        id = uid,
                        displayName = safeName,
                        bio = "Connected on Pulse Chat",
                        coupleId = ""
                    )
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    fun observeUserProfile(uid: String): Flow<UserProfile?> = flow {
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { snapshot ->
                    if (!snapshot.exists()) null
                    else snapshot.toObject(
                        UserProfile::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    logFlowErrorIfSignedIn(error, OperationType.GET, path, uid)
                    throw error
                }
        )
    }

    suspend fun updateUserProfile(
        uid: String,
        displayName: String,
        bio: String,
        activeCouple: CoupleSpace?
    ): Result<Unit> {
        val path = "users/$uid"
        return try {
            val currentUid = requireUserId()
            check(currentUid == uid) { "Session mismatch" }
            val cleanName = displayName.trim().take(60)
            require(cleanName.isNotEmpty()) { "Display name cannot be empty." }
            val cleanBio = bio.trim().take(200)

            val batch = db.batch()
            batch.update(
                db.collection("users").document(uid),
                mapOf(
                    "displayName" to cleanName,
                    "bio" to cleanBio,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            if (activeCouple != null && activeCouple.id.isNotBlank() && activeCouple.status != "DISCONNECTED") {
                val updatedNames = activeCouple.partnerNames.toMutableMap().apply {
                    put(uid, cleanName)
                }
                batch.update(
                    db.collection("couples").document(activeCouple.id),
                    mapOf(
                        "partnerNames" to updatedNames,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- Couple Pairing (6-Digit Invite Code) ---

    suspend fun createCoupleSpace(uid: String, creatorName: String): Result<String> {
        val coupleRef = db.collection("couples").document()
        val coupleId = coupleRef.id
        return try {
            val currentUid = requireUserId()
            check(currentUid == uid) { "Session mismatch" }
            val safeName = creatorName.trim().take(60).ifBlank { "Partner" }

            // Pick an unused 6-digit invite code
            var inviteCode = generateSixDigitCode()
            for (attempt in 0 until 5) {
                val checkSnap = db.collection("invites").document(inviteCode).get().await()
                if (!checkSnap.exists()) break
                inviteCode = generateSixDigitCode()
            }

            val couplePayload = mapOf(
                "memberUids" to listOf(uid),
                "creatorUid" to uid,
                "inviteCode" to inviteCode,
                "partnerNames" to mapOf(uid to safeName),
                "status" to "PENDING",
                "anniversaryDateMillis" to 0L,
                "wallpaperTheme" to "SoftCream",
                "lastMessagePreview" to "",
                "lastMessageSenderUid" to "",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            val invitePayload = mapOf(
                "coupleId" to coupleId,
                "creatorUid" to uid,
                "creatorName" to safeName,
                "used" to false,
                "createdAt" to FieldValue.serverTimestamp()
            )

            val batch = db.batch()
            batch.set(coupleRef, couplePayload)
            batch.set(db.collection("invites").document(inviteCode), invitePayload)
            batch.update(
                db.collection("users").document(uid),
                mapOf(
                    "coupleId" to coupleId,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(inviteCode)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "couples/$coupleId")
            Result.failure(e)
        }
    }

    suspend fun joinCoupleByCode(uid: String, joinerName: String, rawCode: String): Result<String> {
        val code = rawCode.trim().uppercase()
        val invitePath = "invites/$code"
        return try {
            val currentUid = requireUserId()
            check(currentUid == uid) { "Session mismatch" }
            require(code.length == 6 && code.all { it.isDigit() || it in 'A'..'Z' }) {
                "Please enter a valid 6-digit invite code."
            }

            val inviteRef = db.collection("invites").document(code)
            val inviteSnap = inviteRef.get().await()
            if (!inviteSnap.exists()) {
                return Result.failure(IllegalArgumentException("No couple invite found for code $code."))
            }
            val invite = inviteSnap.toObject(
                CoupleInvite::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ) ?: return Result.failure(IllegalStateException("Invalid invite record."))

            if (invite.used) {
                return Result.failure(IllegalStateException("This invite code has already been used."))
            }
            if (invite.creatorUid == uid) {
                return Result.failure(IllegalArgumentException("You cannot join your own invite code. Share it with your partner!"))
            }

            val coupleRef = db.collection("couples").document(invite.coupleId)
            val coupleSnap = coupleRef.get().await()
            if (!coupleSnap.exists()) {
                return Result.failure(IllegalStateException("This couple space is no longer available."))
            }
            val couple = coupleSnap.toObject(
                CoupleSpace::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ) ?: return Result.failure(IllegalStateException("Could not load couple space."))

            if (couple.status != "PENDING" || couple.memberUids.size != 1) {
                return Result.failure(IllegalStateException("This couple space already has two partners connected."))
            }

            val safeName = joinerName.trim().take(60).ifBlank { "Partner" }
            val updatedMembers = listOf(couple.memberUids.first(), uid)
            val updatedNames = couple.partnerNames.toMutableMap().apply {
                put(uid, safeName)
            }

            val batch = db.batch()
            batch.update(
                coupleRef,
                mapOf(
                    "memberUids" to updatedMembers,
                    "partnerNames" to updatedNames,
                    "status" to "CONNECTED",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                inviteRef,
                mapOf(
                    "used" to true,
                    "usedByUid" to uid
                )
            )
            batch.update(
                db.collection("users").document(uid),
                mapOf(
                    "coupleId" to invite.coupleId,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(invite.coupleId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, invitePath)
            Result.failure(e)
        }
    }

    suspend fun cancelPendingCoupleSpace(uid: String, coupleId: String, inviteCode: String): Result<Unit> {
        val path = "couples/$coupleId"
        return try {
            val currentUid = requireUserId()
            check(currentUid == uid) { "Session mismatch" }
            val batch = db.batch()
            if (inviteCode.length == 6) {
                batch.delete(db.collection("invites").document(inviteCode))
            }
            batch.delete(db.collection("couples").document(coupleId))
            batch.update(
                db.collection("users").document(uid),
                mapOf(
                    "coupleId" to "",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun disconnectCoupleSpace(uid: String, coupleId: String): Result<Unit> {
        val path = "couples/$coupleId"
        return try {
            val currentUid = requireUserId()
            check(currentUid == uid) { "Session mismatch" }
            val batch = db.batch()
            batch.update(
                db.collection("couples").document(coupleId),
                mapOf(
                    "status" to "DISCONNECTED",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                db.collection("users").document(uid),
                mapOf(
                    "coupleId" to "",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun clearLocalCoupleLink(uid: String): Result<Unit> {
        val path = "users/$uid"
        return try {
            val currentUid = requireUserId()
            check(currentUid == uid) { "Session mismatch" }
            db.collection("users").document(uid).update(
                mapOf(
                    "coupleId" to "",
                    "updatedAt" to FieldValue.serverTimestamp()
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

    fun observeCoupleSpace(coupleId: String, uid: String): Flow<CoupleSpace?> = flow {
        val path = "couples/$coupleId"
        emitAll(
            db.collection("couples").document(coupleId)
                .snapshots()
                .map { snapshot ->
                    if (!snapshot.exists()) null
                    else snapshot.toObject(
                        CoupleSpace::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    logFlowErrorIfSignedIn(error, OperationType.GET, path, uid)
                    throw error
                }
        )
    }

    suspend fun updateCoupleSettings(
        coupleId: String,
        anniversaryDateMillis: Long? = null,
        wallpaperTheme: String? = null
    ): Result<Unit> {
        val path = "couples/$coupleId"
        return try {
            requireUserId()
            val updates = mutableMapOf<String, Any>(
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (anniversaryDateMillis != null && anniversaryDateMillis >= 0L) {
                updates["anniversaryDateMillis"] = anniversaryDateMillis
            }
            if (wallpaperTheme != null && wallpaperTheme in listOf("SoftCream", "BlushRose", "Candlelight", "VelvetNight")) {
                updates["wallpaperTheme"] = wallpaperTheme
            }
            db.collection("couples").document(coupleId).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- Private Couple Messages ---

    fun observeMessages(coupleId: String, uid: String): Flow<List<CoupleMessage>> = flow {
        val path = "couples/$coupleId/messages"
        emitAll(
            db.collection("couples").document(coupleId)
                .collection("messages")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CoupleMessage::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedBy { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    logFlowErrorIfSignedIn(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    suspend fun sendMessage(
        couple: CoupleSpace,
        senderUid: String,
        senderName: String,
        type: CoupleMessageType,
        content: String,
        latitude: Double? = null,
        longitude: Double? = null,
        locationLabel: String? = null,
        eventId: String? = null,
        eventTitle: String? = null,
        eventTimeMillis: Long? = null,
        mediaUri: String? = null,
        audioDurationSeconds: Int? = null,
        replyTo: CoupleMessage? = null
    ): Result<Unit> {
        val path = "couples/${couple.id}/messages"
        return try {
            val currentUid = requireUserId()
            check(currentUid == senderUid) { "Session mismatch" }
            require(couple.status == "CONNECTED" && couple.memberUids.size == 2) {
                "Connect with your partner first before messaging."
            }

            val safeName = senderName.trim().take(60).ifBlank { "Partner" }
            val safeContent = content.trim().take(2000)

            val rawMap = mutableMapOf<String, Any?>(
                "memberUids" to couple.memberUids,
                "senderUid" to senderUid,
                "senderName" to safeName,
                "type" to type.name,
                "content" to safeContent,
                "latitude" to latitude,
                "longitude" to longitude,
                "locationLabel" to locationLabel?.trim()?.take(200),
                "eventId" to eventId?.take(128),
                "eventTitle" to eventTitle?.trim()?.take(120),
                "eventTimeMillis" to eventTimeMillis,
                "mediaUri" to mediaUri?.take(1000),
                "audioDurationSeconds" to audioDurationSeconds?.coerceIn(0, 600),
                "replyToContent" to replyTo?.content?.take(300),
                "replyToSender" to replyTo?.senderName?.take(60),
                "reactions" to "",
                "readByPartner" to false,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            @Suppress("UNCHECKED_CAST")
            val cleanPayload = rawMap.filterValues { it != null } as Map<String, Any>

            val preview = when (type) {
                CoupleMessageType.TEXT -> safeContent
                CoupleMessageType.LOCATION -> "Shared a location pin: ${locationLabel ?: "View on Map"}"
                CoupleMessageType.EVENT -> "Shared an event: ${eventTitle ?: safeContent}"
                CoupleMessageType.AUDIO -> "Voice note (${audioDurationSeconds ?: 1}s)"
                CoupleMessageType.IMAGE -> "Shared a photo"
                CoupleMessageType.CALL -> safeContent
            }.take(200)

            val msgRef = db.collection("couples").document(couple.id)
                .collection("messages").document()

            val batch = db.batch()
            batch.set(msgRef, cleanPayload)
            batch.update(
                db.collection("couples").document(couple.id),
                mapOf(
                    "lastMessagePreview" to preview,
                    "lastMessageSenderUid" to senderUid,
                    "lastMessageAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleReaction(coupleId: String, message: CoupleMessage, emoji: String): Result<Unit> {
        val path = "couples/$coupleId/messages/${message.id}"
        return try {
            requireUserId()
            require(message.id.isNotBlank()) { "Invalid message id" }
            val currentList = message.reactions.split(",").filter { it.isNotBlank() }.toMutableList()
            if (currentList.contains(emoji)) {
                currentList.remove(emoji)
            } else {
                currentList.add(emoji)
            }
            val updated = currentList.joinToString(",").take(40)
            db.collection("couples").document(coupleId)
                .collection("messages").document(message.id)
                .update(
                    mapOf(
                        "reactions" to updated,
                        "updatedAt" to FieldValue.serverTimestamp()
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

    suspend fun markPartnerMessagesRead(
        coupleId: String,
        messages: List<CoupleMessage>,
        myUid: String
    ): Result<Unit> {
        val unread = messages.filter { it.senderUid != myUid && !it.readByPartner && it.id.isNotBlank() }
        if (unread.isEmpty()) return Result.success(Unit)
        val path = "couples/$coupleId/messages"
        return try {
            requireUserId()
            val batch = db.batch()
            unread.take(25).forEach { msg ->
                val ref = db.collection("couples").document(coupleId)
                    .collection("messages").document(msg.id)
                batch.update(
                    ref,
                    mapOf(
                        "readByPartner" to true,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteMessage(coupleId: String, messageId: String): Result<Unit> {
        val path = "couples/$coupleId/messages/$messageId"
        return try {
            requireUserId()
            require(messageId.isNotBlank())
            db.collection("couples").document(coupleId)
                .collection("messages").document(messageId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- Shared Couple Events ---

    fun observeEvents(coupleId: String, uid: String): Flow<List<CoupleEvent>> = flow {
        val path = "couples/$coupleId/events"
        emitAll(
            db.collection("couples").document(coupleId)
                .collection("events")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CoupleEvent::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedBy { it.eventTimeMillis }
                }
                .catch { error ->
                    logFlowErrorIfSignedIn(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    suspend fun createEvent(
        couple: CoupleSpace,
        creatorUid: String,
        title: String,
        category: EventCategory,
        eventTimeMillis: Long,
        venueName: String,
        latitude: Double?,
        longitude: Double?,
        notes: String,
        checklistItems: List<String>
    ): Result<String> {
        val path = "couples/${couple.id}/events"
        return try {
            val currentUid = requireUserId()
            check(currentUid == creatorUid) { "Session mismatch" }
            require(couple.status == "CONNECTED" && couple.memberUids.size == 2) {
                "Connect with your partner to plan shared events."
            }
            val cleanTitle = title.trim().take(120)
            require(cleanTitle.isNotEmpty()) { "Event title is required." }

            val encodedChecklist = checklistItems
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .take(20)
                .map { ChecklistEntry(text = it.take(100), done = false).encode() }

            val rawMap = mutableMapOf<String, Any?>(
                "memberUids" to couple.memberUids,
                "createdByUid" to creatorUid,
                "title" to cleanTitle,
                "category" to category.name,
                "eventTimeMillis" to eventTimeMillis.coerceAtLeast(0L),
                "venueName" to venueName.trim().take(160),
                "latitude" to latitude,
                "longitude" to longitude,
                "notes" to notes.trim().take(500),
                "checklist" to encodedChecklist,
                "confirmedUids" to listOf(creatorUid),
                "completed" to false,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            @Suppress("UNCHECKED_CAST")
            val cleanPayload = rawMap.filterValues { it != null } as Map<String, Any>

            val eventRef = db.collection("couples").document(couple.id)
                .collection("events").document()
            eventRef.set(cleanPayload).await()
            Result.success(eventRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleEventChecklistItem(
        coupleId: String,
        event: CoupleEvent,
        index: Int
    ): Result<Unit> {
        val path = "couples/$coupleId/events/${event.id}"
        return try {
            requireUserId()
            val entries = event.parsedChecklist().toMutableList()
            if (index !in entries.indices) return Result.success(Unit)
            entries[index] = entries[index].copy(done = !entries[index].done)
            db.collection("couples").document(coupleId)
                .collection("events").document(event.id)
                .update(
                    mapOf(
                        "checklist" to entries.map { it.encode() },
                        "updatedAt" to FieldValue.serverTimestamp()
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

    suspend fun toggleEventRsvp(
        coupleId: String,
        event: CoupleEvent,
        myUid: String
    ): Result<Unit> {
        val path = "couples/$coupleId/events/${event.id}"
        return try {
            requireUserId()
            val current = event.confirmedUids.toMutableList()
            if (current.contains(myUid)) {
                current.remove(myUid)
            } else if (current.size < 2) {
                current.add(myUid)
            }
            db.collection("couples").document(coupleId)
                .collection("events").document(event.id)
                .update(
                    mapOf(
                        "confirmedUids" to current,
                        "updatedAt" to FieldValue.serverTimestamp()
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

    suspend fun toggleEventCompleted(coupleId: String, event: CoupleEvent): Result<Unit> {
        val path = "couples/$coupleId/events/${event.id}"
        return try {
            requireUserId()
            db.collection("couples").document(coupleId)
                .collection("events").document(event.id)
                .update(
                    mapOf(
                        "completed" to !event.completed,
                        "updatedAt" to FieldValue.serverTimestamp()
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

    suspend fun deleteEvent(coupleId: String, eventId: String): Result<Unit> {
        val path = "couples/$coupleId/events/$eventId"
        return try {
            requireUserId()
            db.collection("couples").document(coupleId)
                .collection("events").document(eventId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- Real-Time Couple Calls & Call History ---

    fun observeCalls(coupleId: String, uid: String): Flow<List<CoupleCall>> = flow {
        val path = "couples/$coupleId/calls"
        emitAll(
            db.collection("couples").document(coupleId)
                .collection("calls")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CoupleCall::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    logFlowErrorIfSignedIn(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    suspend fun startCallSession(
        couple: CoupleSpace,
        callerUid: String,
        callerName: String,
        callType: CallType
    ): Result<String> {
        val path = "couples/${couple.id}/calls"
        return try {
            val currentUid = requireUserId()
            check(currentUid == callerUid) { "Session mismatch" }
            require(couple.status == "CONNECTED" && couple.memberUids.size == 2) {
                "Connect with your partner before placing a call."
            }
            val calleeUid = couple.partnerUidFor(callerUid)
                ?: return Result.failure(IllegalStateException("Partner not found in couple space."))
            val safeCallerName = callerName.trim().take(60).ifBlank { "Partner" }
            val safeCalleeName = couple.partnerNameFor(callerUid).trim().take(60).ifBlank { "Partner" }
            val isVideo = callType == CallType.VIDEO

            val callRef = db.collection("couples").document(couple.id)
                .collection("calls").document()

            val payload = mapOf(
                "memberUids" to couple.memberUids,
                "callerUid" to callerUid,
                "callerName" to safeCallerName,
                "calleeUid" to calleeUid,
                "calleeName" to safeCalleeName,
                "callType" to callType.name,
                "status" to CallStatus.RINGING.name,
                "callerMuted" to false,
                "calleeMuted" to false,
                "callerVideoEnabled" to isVideo,
                "calleeVideoEnabled" to isVideo,
                "lastReaction" to "",
                "lastReactionSenderUid" to "",
                "lastReactionNonce" to 0L,
                "durationSeconds" to 0L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            callRef.set(payload).await()
            Result.success(callRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun acceptCallSession(coupleId: String, callId: String): Result<Unit> {
        val path = "couples/$coupleId/calls/$callId"
        return try {
            requireUserId()
            db.collection("couples").document(coupleId)
                .collection("calls").document(callId)
                .update(
                    mapOf(
                        "status" to CallStatus.CONNECTED.name,
                        "connectedAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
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

    suspend fun finishCallAndLogSummary(
        couple: CoupleSpace,
        call: CoupleCall,
        actorUid: String,
        actorName: String,
        terminalStatus: CallStatus,
        durationSeconds: Long
    ): Result<Unit> {
        val path = "couples/${couple.id}/calls/${call.id}"
        return try {
            val currentUid = requireUserId()
            check(currentUid == actorUid) { "Session mismatch" }
            require(terminalStatus in listOf(CallStatus.ENDED, CallStatus.DECLINED, CallStatus.MISSED)) {
                "Invalid terminal call status."
            }
            val safeDuration = durationSeconds.coerceIn(0L, 86400L)
            val safeActorName = actorName.trim().take(60).ifBlank { "Partner" }
            val callLabel = if (call.parsedType() == CallType.VIDEO) "Video call" else "Voice call"

            val summaryText = when (terminalStatus) {
                CallStatus.ENDED -> {
                    val mins = safeDuration / 60
                    val secs = safeDuration % 60
                    val durLabel = String.format(java.util.Locale.US, "%02d:%02d", mins, secs)
                    "$callLabel • $durLabel"
                }
                CallStatus.DECLINED -> "Declined ${callLabel.lowercase(java.util.Locale.US)}"
                CallStatus.MISSED -> "Missed ${callLabel.lowercase(java.util.Locale.US)}"
                else -> callLabel
            }

            val callRef = db.collection("couples").document(couple.id)
                .collection("calls").document(call.id)
            val msgRef = db.collection("couples").document(couple.id)
                .collection("messages").document()
            val coupleRef = db.collection("couples").document(couple.id)

            val batch = db.batch()
            batch.update(
                callRef,
                mapOf(
                    "status" to terminalStatus.name,
                    "durationSeconds" to safeDuration,
                    "endedAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                msgRef,
                mapOf(
                    "memberUids" to couple.memberUids,
                    "senderUid" to actorUid,
                    "senderName" to safeActorName,
                    "type" to CoupleMessageType.CALL.name,
                    "content" to summaryText,
                    "callId" to call.id.take(128),
                    "callType" to call.parsedType().name,
                    "callStatus" to terminalStatus.name,
                    "callDurationSeconds" to safeDuration,
                    "reactions" to "",
                    "readByPartner" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                coupleRef,
                mapOf(
                    "lastMessagePreview" to summaryText.take(200),
                    "lastMessageSenderUid" to actorUid,
                    "lastMessageAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateCallMediaFlags(
        coupleId: String,
        call: CoupleCall,
        myUid: String,
        muted: Boolean? = null,
        videoEnabled: Boolean? = null
    ): Result<Unit> {
        val path = "couples/$coupleId/calls/${call.id}"
        return try {
            requireUserId()
            val isCaller = call.isCaller(myUid)
            val updates = mutableMapOf<String, Any>(
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (muted != null) {
                updates[if (isCaller) "callerMuted" else "calleeMuted"] = muted
            }
            if (videoEnabled != null) {
                updates[if (isCaller) "callerVideoEnabled" else "calleeVideoEnabled"] = videoEnabled
                if (videoEnabled && call.parsedType() != CallType.VIDEO) {
                    updates["callType"] = CallType.VIDEO.name
                }
            }
            db.collection("couples").document(coupleId)
                .collection("calls").document(call.id)
                .update(updates)
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun sendCallReaction(
        coupleId: String,
        call: CoupleCall,
        senderUid: String,
        emoji: String
    ): Result<Unit> {
        val path = "couples/$coupleId/calls/${call.id}"
        return try {
            requireUserId()
            val cleanEmoji = emoji.trim().take(16)
            if (cleanEmoji.isEmpty()) return Result.success(Unit)
            db.collection("couples").document(coupleId)
                .collection("calls").document(call.id)
                .update(
                    mapOf(
                        "lastReaction" to cleanEmoji,
                        "lastReactionSenderUid" to senderUid,
                        "lastReactionNonce" to (call.lastReactionNonce + 1L),
                        "updatedAt" to FieldValue.serverTimestamp()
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

    suspend fun deleteCallHistoryItem(coupleId: String, callId: String): Result<Unit> {
        val path = "couples/$coupleId/calls/$callId"
        return try {
            requireUserId()
            db.collection("couples").document(coupleId)
                .collection("calls").document(callId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- WebRTC Signaling (SDP Offer/Answer & ICE Candidates) ---

    suspend fun publishCallOffer(
        coupleId: String,
        callId: String,
        offerSdp: String
    ): Result<Unit> {
        val path = "couples/$coupleId/calls/$callId"
        return try {
            requireUserId()
            val cleanSdp = offerSdp.take(32768)
            require(cleanSdp.isNotEmpty()) { "SDP offer cannot be empty." }
            db.collection("couples").document(coupleId)
                .collection("calls").document(callId)
                .update(
                    mapOf(
                        "offerSdp" to cleanSdp,
                        "offerType" to "OFFER",
                        "updatedAt" to FieldValue.serverTimestamp()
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

    suspend fun publishCallAnswer(
        coupleId: String,
        callId: String,
        answerSdp: String
    ): Result<Unit> {
        val path = "couples/$coupleId/calls/$callId"
        return try {
            requireUserId()
            val cleanSdp = answerSdp.take(32768)
            require(cleanSdp.isNotEmpty()) { "SDP answer cannot be empty." }
            db.collection("couples").document(coupleId)
                .collection("calls").document(callId)
                .update(
                    mapOf(
                        "answerSdp" to cleanSdp,
                        "answerType" to "ANSWER",
                        "updatedAt" to FieldValue.serverTimestamp()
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

    suspend fun addIceCandidate(
        coupleId: String,
        callId: String,
        memberUids: List<String>,
        senderUid: String,
        sdpMid: String,
        sdpMLineIndex: Int,
        candidate: String
    ): Result<Unit> {
        val path = "couples/$coupleId/calls/$callId/candidates"
        return try {
            val currentUid = requireUserId()
            check(currentUid == senderUid) { "Session mismatch" }
            val cleanCandidate = candidate.take(2048)
            if (cleanCandidate.isBlank() || memberUids.size != 2) return Result.success(Unit)
            val payload = mapOf(
                "memberUids" to memberUids,
                "senderUid" to senderUid,
                "sdpMid" to sdpMid.take(128),
                "sdpMLineIndex" to sdpMLineIndex.coerceIn(0, 32),
                "candidate" to cleanCandidate,
                "createdAt" to FieldValue.serverTimestamp()
            )
            db.collection("couples").document(coupleId)
                .collection("calls").document(callId)
                .collection("candidates")
                .document()
                .set(payload)
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    fun observeIceCandidates(
        coupleId: String,
        callId: String,
        uid: String
    ): Flow<List<CallIceCandidate>> = flow {
        val path = "couples/$coupleId/calls/$callId/candidates"
        emitAll(
            db.collection("couples").document(coupleId)
                .collection("calls").document(callId)
                .collection("candidates")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CallIceCandidate::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    logFlowErrorIfSignedIn(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    private fun logFlowErrorIfSignedIn(
        error: Throwable,
        operationType: OperationType,
        path: String,
        uid: String
    ) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) return
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(exceptionToLog, operationType, path)
        }
    }
}
