package app.khairiyat.live

import app.khairiyat.core.ask.AskCoordinator
import app.khairiyat.core.ask.LiveChannel
import app.khairiyat.core.ask.TooSoonException
import app.khairiyat.core.ask.LiveUpdate
import app.khairiyat.core.mode.Plugin
import app.khairiyat.core.mode.QuotaExceededException
import app.khairiyat.core.mode.QuotaGuard
import app.khairiyat.core.model.Fix
import app.khairiyat.core.model.LatLng
import app.khairiyat.core.model.Person
import app.khairiyat.core.respond.LiveRequest
import app.khairiyat.core.respond.LiveUplink
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.DocumentChange
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions
import com.google.android.gms.tasks.Task
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import java.io.IOException
import java.time.Instant
import java.time.ZonedDateTime
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random

/** The internet is there but Firebase did not answer in time. Treated like no internet: use texts. */
class LiveUnavailableException(msg: String) : IOException(msg)

/**
 * Everything Khairiyat keeps in Firebase (Firestore, free Spark plan, no card).
 *
 *   pairCodes/{code}                    one-time code to link two phones, valid 15 minutes
 *   usage/{yyyy-MM-dd}                  shared count of writes today, for every family together
 *   families/{fid}/members/{uid}        name, phone
 *   families/{fid}/sessions/{sid}       one live session: who asked whom, status, latest position
 *   families/{fid}/throttle/{uid}       when this phone last started a live session (anti-spam)
 *
 * Positions are overwritten in place, never kept as a history. The free plan has no TTL policies,
 * so the phones delete finished sessions and old link codes themselves (see [cleanUp]).
 */
class FirebaseLive(private val quota: QuotaGuard, private val timings: android.content.SharedPreferences) {
    private val db by lazy {
        if (app.khairiyat.BuildConfig.DEBUG) FirebaseFirestore.setLoggingEnabled(true)
        FirebaseFirestore.getInstance()
    }
    private val auth by lazy { FirebaseAuth.getInstance() }

    suspend fun uid(): String {
        auth.currentUser?.let { return it.uid }
        return guard { auth.signInAnonymously() }.user?.uid ?: throw LiveUnavailableException("No sign-in")
    }

    /** Runs one Firebase call, turning "allowance used up" into [QuotaExceededException]. */
    internal suspend fun <T> guard(timeoutMs: Long = 15_000, call: () -> Task<T>): T {
        try {
            // Not withTimeoutOrNull: writes succeed with a null result, which must not read as a timeout.
            return withTimeout(timeoutMs) { call().await() }
        } catch (e: TimeoutCancellationException) {
            throw LiveUnavailableException("Firebase did not answer in ${timeoutMs / 1000}s")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw translate(e)
        }
    }

    internal fun translate(e: Throwable): Exception = when {
        e is QuotaExceededException -> e
        e is FirebaseFirestoreException && e.code == FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED ->
            QuotaExceededException(Plugin.LIVE_SYNC, e)
        e.message?.contains("quota", ignoreCase = true) == true -> QuotaExceededException(Plugin.LIVE_SYNC, e)
        e is Exception -> e
        else -> IOException(e)
    }

    private fun family(fid: String) = db.collection("families").document(fid)

    // ---- Shared allowance ------------------------------------------------------------------

    private fun usageDoc(): DocumentReference {
        val day = ZonedDateTime.now(QuotaGuard.PACIFIC).toLocalDate().toString()
        return db.collection("usage").document(day)
    }

    /** Reads today's shared count, so every phone can see the limit coming, not only the one that hits it. */
    suspend fun refreshSharedUsage() {
        val snap = guard { usageDoc().get() }
        quota.reportShared(Plugin.LIVE_SYNC, snap.getLong("writes") ?: 0L)
    }

    private suspend fun addSharedUsage(n: Long) {
        guard { usageDoc().set(mapOf("writes" to FieldValue.increment(n)), SetOptions.merge()) }
    }

    // ---- Linking phones --------------------------------------------------------------------

    /** [joinedAt] (ms) tells a phone's new record from the one it left behind when the app was reinstalled. */
    data class Linked(val familyId: String, val memberId: String, val name: String, val phone: String, val joinedAt: Long = 0)

    private fun expireIn(seconds: Long) = Timestamp(java.util.Date(System.currentTimeMillis() + seconds * 1000))

    /**
     * "Unlink and delete": removes this phone's name and number from the family and deletes its
     * anonymous Firebase account, with its link codes and sessions. Texts keep working.
     */
    suspend fun leaveFamilies(familyIds: List<String>) {
        val user = auth.currentUser ?: return
        deleteMyCodes(user.uid) { true }
        for (familyId in familyIds) {
            val sessions = family(familyId).collection("sessions")
            for (field in listOf("from", "to")) deleteAll(guard { sessions.whereEqualTo(field, user.uid).get() }.documents)
            // The anti-spam stamp may only go together with the member record (see firestore.rules).
            val fam = family(familyId)
            guard { db.batch().delete(fam.collection("throttle").document(user.uid)).delete(fam.collection("members").document(user.uid)).commit() }
        }
        guard { user.delete() }
    }

    /**
     * The free plan has no TTL policies, so the phones clean up: this phone's expired link codes,
     * and the family's sessions over a day old (left behind if a phone died mid-session).
     */
    suspend fun cleanUp(familyIds: List<String>) {
        val me = auth.currentUser?.uid ?: return // never signed in: nothing of ours to delete
        val now = System.currentTimeMillis()
        deleteMyCodes(me) { (it.getLong("expiresAt") ?: 0) < now }
        for (familyId in familyIds) {
            deleteAll(guard { family(familyId).collection("sessions").whereLessThan("expireAt", Timestamp.now()).get() }.documents)
        }
    }

    private suspend fun deleteMyCodes(me: String, which: (DocumentSnapshot) -> Boolean) =
        deleteAll(guard { db.collection("pairCodes").whereEqualTo("memberId", me).get() }.documents.filter(which))

    // Not awaited: Firestore queues deletes and sends them when it can, so clean-up never holds anything up.
    private fun deleteAll(docs: List<DocumentSnapshot>) = docs.forEach { it.reference.delete() }

    /** On Mum's phone: makes a 6-digit code the other phone types in. */
    suspend fun createPairCode(familyId: String?, myName: String, myPhone: String): Pair<String, String> {
        val me = uid()
        // A new code replaces any older one, so only one name-and-number record exists at a time.
        runCatching { deleteMyCodes(me) { true } }
        val fid = familyId ?: db.collection("families").document().id
        guard { family(fid).set(mapOf("createdAt" to FieldValue.serverTimestamp()), SetOptions.merge()) }
        guard { family(fid).collection("members").document(me).set(mapOf("name" to myName, "phone" to myPhone, "joinedAt" to FieldValue.serverTimestamp())) }
        // Another family may hold the same 6 numbers right now: the rules refuse overwriting a
        // code, so pick another. With many families this happens now and then.
        repeat(5) { attempt ->
            val code = "%06d".format(Random.nextInt(0, 1_000_000))
            try {
                guard {
                    db.collection("pairCodes").document(code).set(mapOf(
                        "familyId" to fid, "memberId" to me, "name" to myName, "phone" to myPhone,
                        "expiresAt" to Instant.now().plusSeconds(15 * 60).toEpochMilli(),
                        "expireAt" to expireIn(15 * 60),
                    ))
                }
                return code to fid
            } catch (e: FirebaseFirestoreException) {
                if (e.code != FirebaseFirestoreException.Code.PERMISSION_DENIED || attempt == 4) throw e
            }
        }
        error("unreachable")
    }

    /** On your phone: joins the family behind [code]. */
    suspend fun joinWithCode(code: String, myName: String, myPhone: String): Linked? {
        val me = uid()
        val snap = guard { db.collection("pairCodes").document(code.filter(Char::isDigit)).get() }
        if (!snap.exists() || (snap.getLong("expiresAt") ?: 0) < System.currentTimeMillis()) return null
        val fid = snap.getString("familyId") ?: return null
        guard { family(fid).collection("members").document(me).set(mapOf("name" to myName, "phone" to myPhone, "joinedAt" to FieldValue.serverTimestamp())) }
        // Used once: delete it now rather than leave a name and number behind.
        runCatching { guard(5_000) { db.collection("pairCodes").document(code.filter(Char::isDigit)).delete() } }
        return Linked(fid, snap.getString("memberId")!!, snap.getString("name") ?: "", snap.getString("phone") ?: "")
    }

    /** Members of the family, so Mum's phone can match a linked phone to someone on her list. */
    fun members(familyId: String): Flow<List<Linked>> = callbackFlow {
        val reg = family(familyId).collection("members").addSnapshotListener { snap, err ->
            if (err != null) { close(translate(err)); return@addSnapshotListener }
            trySend(snap!!.documents.map { Linked(familyId, it.id, it.getString("name") ?: "", it.getString("phone") ?: "", it.getTimestamp("joinedAt")?.toDate()?.time ?: 0) })
        }
        awaitClose { reg.remove() }
    }

    // ---- Asking (your phone) ---------------------------------------------------------------

    /** [familyId] gives the live family of the person being asked. */
    fun channel(familyId: (Person) -> String?): LiveChannel = object : LiveChannel {

        override suspend fun requestLive(person: Person): String {
            val fid = familyId(person) ?: throw LiveUnavailableException("Not linked")
            refreshSharedUsage()
            if (!quota.canSpend(Plugin.LIVE_SYNC, AskCoordinator.LIVE_SESSION_COST)) throw QuotaExceededException(Plugin.LIVE_SYNC)
            // The rules allow one new session a minute per phone; don't ask them for a second.
            val t = System.currentTimeMillis()
            if (t - timings.getLong("lastLiveStart", 0L) in 0 until 60_000) throw TooSoonException()
            val ref = family(fid).collection("sessions").document()
            val me = uid()
            guard {
                db.batch()
                    .set(family(fid).collection("throttle").document(me), mapOf("last" to FieldValue.serverTimestamp()))
                    .set(ref, mapOf(
                        "from" to me, "to" to person.liveMemberId, "status" to "requested",
                        "createdAt" to FieldValue.serverTimestamp(),
                        // A session lasts 30 minutes; cleanUp deletes it after this if neither phone did.
                        "expireAt" to expireIn(3600),
                    ))
                    .commit()
            }
            timings.edit().putLong("lastLiveStart", t).apply()
            // Book the whole session against the shared count up front.
            addSharedUsage(AskCoordinator.LIVE_SESSION_COST)
            return ref.id
        }

        override fun updates(person: Person, sessionId: String): Flow<LiveUpdate> {
            val fid = familyId(person) ?: throw LiveUnavailableException("Not linked")
            val ref = family(fid).collection("sessions").document(sessionId)
            return channelFlow {
                // "Still watching": their phone stops sharing if this goes quiet (the app was closed).
                val beat = launch {
                    while (true) {
                        delay(WATCHING_EVERY_MS)
                        runCatching { guard(5_000) { ref.update("seenAt", FieldValue.serverTimestamp()) } }
                    }
                }
                docFlow(ref).transformWhile { snap ->
                    val u = toUpdate(snap)
                    if (u != null) emit(u)
                    val done = u is LiveUpdate.Ended || u is LiveUpdate.MovedToTexts || u is LiveUpdate.Paused
                    // Mum's phone writes nothing after "ended", "texts" or "paused", so the record can go.
                    // After our own "stopped" it may still be writing: it deletes the record itself.
                    if (done && snap.getString("status") != "stopped") runCatching { guard(5_000) { snap.reference.delete() } }
                    !done
                }.collect { send(it) }
                beat.cancel()
            }
        }

        override suspend fun stopLive(person: Person, sessionId: String) {
            val fid = familyId(person) ?: return
            guard(5_000) { family(fid).collection("sessions").document(sessionId).update("status", "stopped") }
        }
    }

    private fun toUpdate(snap: DocumentSnapshot): LiveUpdate? = when (snap.getString("status")) {
        "live" -> {
            val lat = snap.getDouble("lat"); val lng = snap.getDouble("lng")
            if (lat == null || lng == null) null else LiveUpdate.Position(
                Fix(
                    LatLng(lat, lng), (snap.getDouble("acc") ?: 50.0).toFloat(),
                    Instant.ofEpochMilli(snap.getLong("time") ?: System.currentTimeMillis()),
                    snap.getLong("battery")?.toInt(), snap.getBoolean("fresh") ?: true,
                ),
                snap.getString("place"),
                Instant.ofEpochMilli(snap.getLong("endsAt") ?: 0),
            )
        }
        "paused" -> LiveUpdate.Paused(snap.getString("backAt") ?: "")
        "texts" -> LiveUpdate.MovedToTexts
        "ended", "stopped" -> LiveUpdate.Ended
        else -> null
    }

    private fun docFlow(ref: DocumentReference): Flow<DocumentSnapshot> = callbackFlow {
        val reg = ref.addSnapshotListener { snap, err ->
            if (err != null) { close(translate(err)); return@addSnapshotListener }
            if (snap != null && snap.exists() && !snap.metadata.hasPendingWrites()) trySend(snap)
        }
        awaitClose { reg.remove() }
    }

    // ---- Answering (Mum's phone) -----------------------------------------------------------

    /** New live requests addressed to this phone. */
    fun requests(familyId: String, myUid: String): Flow<LiveRequest> = callbackFlow {
        val reg = family(familyId).collection("sessions")
            .whereEqualTo("to", myUid).whereEqualTo("status", "requested")
            .addSnapshotListener { snap, err ->
                if (err != null) { close(translate(err)); return@addSnapshotListener }
                snap!!.documentChanges.filter { it.type == DocumentChange.Type.ADDED }.forEach {
                    trySend(LiveRequest(it.document.id, it.document.getString("from") ?: ""))
                }
            }
        awaitClose { reg.remove() }
    }

    fun uplink(familyId: () -> String?): LiveUplink = object : LiveUplink {
        private val watching = ConcurrentHashMap<String, ListenerRegistration>()
        private val stopped = ConcurrentHashMap.newKeySet<String>()
        /** Per session: the asker's last "still watching" mark, and when this phone saw it change. */
        private val seen = ConcurrentHashMap<String, Pair<Any?, Long>>()

        private fun ref(sid: String) = family(familyId() ?: throw LiveUnavailableException("Not linked"))
            .collection("sessions").document(sid)

        private fun watch(sid: String) {
            watching.getOrPut(sid) {
                seen[sid] = null to System.currentTimeMillis()
                ref(sid).addSnapshotListener { snap, _ ->
                    if (snap != null && (!snap.exists() || snap.getString("status") == "stopped")) stopped += sid
                    val mark = snap?.get("seenAt")
                    // Our own clock, not the server's, so a wrong phone clock can't end it early.
                    if (mark != null && mark != seen[sid]?.first) seen[sid] = mark to System.currentTimeMillis()
                }
            }
        }

        override suspend fun publish(sessionId: String, fix: Fix, placeName: String?, endsAt: Instant) {
            watch(sessionId)
            if (sessionId in stopped) return
            try { guard {
                ref(sessionId).update(mapOf(
                    "status" to "live", "lat" to fix.at.lat, "lng" to fix.at.lng, "acc" to fix.accuracyM.toDouble(),
                    "time" to fix.time.toEpochMilli(), "battery" to fix.batteryPct, "fresh" to fix.fresh,
                    "place" to placeName, "endsAt" to endsAt.toEpochMilli(),
                ))
            } } catch (e: FirebaseFirestoreException) {
                // The record is gone (the asker stopped and it was cleaned up): stop quietly, no text.
                if (e.code == FirebaseFirestoreException.Code.NOT_FOUND) stopped += sessionId else throw e
            }
        }

        override suspend fun publishPaused(sessionId: String, backAt: String) {
            guard { ref(sessionId).update(mapOf("status" to "paused", "backAt" to backAt)) }
        }

        override suspend fun publishMovedToTexts(sessionId: String) {
            guard(5_000) { ref(sessionId).update("status", "texts") }
            close(sessionId)
        }

        override suspend fun isStopped(sessionId: String): Boolean {
            val quiet = seen[sessionId]?.let { System.currentTimeMillis() - it.second > WATCHING_GONE_MS } == true
            if (sessionId !in stopped && !quiet) return false
            // The asker stopped, or closed the app: we write nothing more, so delete the record.
            runCatching { guard(5_000) { ref(sessionId).delete() } }
            close(sessionId)
            return true
        }

        override suspend fun end(sessionId: String) {
            // Clear the position when the session ends: nothing is kept.
            runCatching {
                guard {
                    ref(sessionId).update(mapOf("status" to "ended", "lat" to null, "lng" to null, "place" to null))
                }
            }
            close(sessionId)
        }

        private fun close(sid: String) { watching.remove(sid)?.remove(); stopped -= sid; seen -= sid }
    }

    private companion object {
        /** The asker marks the session this often while watching. */
        const val WATCHING_EVERY_MS = 4 * 60_000L
        /** No mark for this long: the asker's app is gone, so stop sharing. */
        const val WATCHING_GONE_MS = 9 * 60_000L
    }
}
