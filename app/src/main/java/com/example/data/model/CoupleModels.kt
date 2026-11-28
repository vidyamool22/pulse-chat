package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class CoupleMessageType {
    TEXT,
    AUDIO,
    IMAGE,
    LOCATION,
    EVENT,
    CALL;

    companion object {
        fun fromRaw(raw: String): CoupleMessageType =
            entries.firstOrNull { it.name == raw } ?: TEXT
    }
}

enum class CallType(val label: String) {
    VOICE("Voice Call"),
    VIDEO("Video Call");

    companion object {
        fun fromRaw(raw: String?): CallType =
            entries.firstOrNull { it.name == raw } ?: VOICE
    }
}

enum class CallStatus {
    RINGING,
    CONNECTED,
    ENDED,
    DECLINED,
    MISSED;

    companion object {
        fun fromRaw(raw: String?): CallStatus =
            entries.firstOrNull { it.name == raw } ?: ENDED
    }
}

enum class EventCategory(val label: String) {
    DATE_NIGHT("Date Night"),
    DINNER("Dinner"),
    TRIP("Getaway"),
    MOVIE("Movie"),
    ANNIVERSARY("Anniversary"),
    OTHER("Special Plan");

    companion object {
        fun fromRaw(raw: String): EventCategory =
            entries.firstOrNull { it.name == raw } ?: OTHER
    }
}

data class ChecklistEntry(
    val text: String,
    val done: Boolean
) {
    fun encode(): String = "${if (done) "1" else "0"}|$text"

    companion object {
        fun decode(raw: String): ChecklistEntry {
            val done = raw.startsWith("1|")
            val text = if (raw.length >= 2 && (raw.startsWith("0|") || raw.startsWith("1|"))) {
                raw.substring(2)
            } else {
                raw
            }
            return ChecklistEntry(text = text, done = done)
        }
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val displayName: String = "",
    val bio: String = "",
    val coupleId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CoupleInvite(
    @DocumentId val code: String = "",
    val coupleId: String = "",
    val creatorUid: String = "",
    val creatorName: String = "",
    val used: Boolean = false,
    val usedByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CoupleSpace(
    @DocumentId val id: String = "",
    val memberUids: List<String> = emptyList(),
    val creatorUid: String = "",
    val inviteCode: String = "",
    val partnerNames: Map<String, String> = emptyMap(),
    val status: String = "PENDING",
    val anniversaryDateMillis: Long = 0L,
    val wallpaperTheme: String = "SoftCream",
    val lastMessagePreview: String = "",
    val lastMessageSenderUid: String = "",
    @ServerTimestamp val lastMessageAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun partnerUidFor(myUid: String): String? =
        memberUids.firstOrNull { it != myUid }

    fun partnerNameFor(myUid: String): String {
        val partnerUid = partnerUidFor(myUid)
        return partnerUid?.let { partnerNames[it] }?.takeIf { it.isNotBlank() } ?: "My Partner"
    }

    fun myNameFor(myUid: String, fallback: String): String =
        partnerNames[myUid]?.takeIf { it.isNotBlank() } ?: fallback
}

@Keep
@IgnoreExtraProperties
data class CoupleMessage(
    @DocumentId val id: String = "",
    val memberUids: List<String> = emptyList(),
    val senderUid: String = "",
    val senderName: String = "",
    val type: String = "TEXT",
    val content: String = "",
    val latitude: Double? = null,
    val longitude: Double? = null,
    val locationLabel: String? = null,
    val eventId: String? = null,
    val eventTitle: String? = null,
    val eventTimeMillis: Long? = null,
    val mediaUri: String? = null,
    val audioDurationSeconds: Long? = null,
    val replyToContent: String? = null,
    val replyToSender: String? = null,
    val callId: String? = null,
    val callType: String? = null,
    val callStatus: String? = null,
    val callDurationSeconds: Long? = null,
    val reactions: String = "",
    val readByPartner: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun parsedType(): CoupleMessageType = CoupleMessageType.fromRaw(type)
}

@Keep
@IgnoreExtraProperties
data class CoupleEvent(
    @DocumentId val id: String = "",
    val memberUids: List<String> = emptyList(),
    val createdByUid: String = "",
    val title: String = "",
    val category: String = "DATE_NIGHT",
    val eventTimeMillis: Long = 0L,
    val venueName: String = "",
    val latitude: Double? = null,
    val longitude: Double? = null,
    val notes: String = "",
    val checklist: List<String> = emptyList(),
    val confirmedUids: List<String> = emptyList(),
    val completed: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun parsedCategory(): EventCategory = EventCategory.fromRaw(category)

    fun parsedChecklist(): List<ChecklistEntry> = checklist.map { ChecklistEntry.decode(it) }
}

@Keep
@IgnoreExtraProperties
data class CoupleCall(
    @DocumentId val id: String = "",
    val memberUids: List<String> = emptyList(),
    val callerUid: String = "",
    val callerName: String = "",
    val calleeUid: String = "",
    val calleeName: String = "",
    val callType: String = "VOICE",
    val status: String = "RINGING",
    val callerMuted: Boolean = false,
    val calleeMuted: Boolean = false,
    val callerVideoEnabled: Boolean = false,
    val calleeVideoEnabled: Boolean = false,
    val lastReaction: String = "",
    val lastReactionSenderUid: String = "",
    val lastReactionNonce: Long = 0L,
    val durationSeconds: Long = 0L,
    val offerSdp: String? = null,
    val offerType: String? = null,
    val answerSdp: String? = null,
    val answerType: String? = null,
    @ServerTimestamp val connectedAt: Timestamp? = null,
    @ServerTimestamp val endedAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun parsedType(): CallType = CallType.fromRaw(callType)

    fun parsedStatus(): CallStatus = CallStatus.fromRaw(status)

    fun isActive(): Boolean = status == "RINGING" || status == "CONNECTED"

    fun isCaller(uid: String): Boolean = callerUid == uid

    fun isIncomingFor(uid: String): Boolean = status == "RINGING" && calleeUid == uid

    fun isMyMuted(uid: String): Boolean = if (isCaller(uid)) callerMuted else calleeMuted

    fun isPartnerMuted(uid: String): Boolean = if (isCaller(uid)) calleeMuted else callerMuted

    fun isMyVideoEnabled(uid: String): Boolean = if (isCaller(uid)) callerVideoEnabled else calleeVideoEnabled

    fun isPartnerVideoEnabled(uid: String): Boolean = if (isCaller(uid)) calleeVideoEnabled else callerVideoEnabled

    fun partnerNameFor(uid: String): String =
        if (isCaller(uid)) calleeName.ifBlank { "My Partner" } else callerName.ifBlank { "My Partner" }
}

@Keep
@IgnoreExtraProperties
data class CallIceCandidate(
    @DocumentId val id: String = "",
    val memberUids: List<String> = emptyList(),
    val senderUid: String = "",
    val sdpMid: String = "",
    val sdpMLineIndex: Int = 0,
    val candidate: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)
