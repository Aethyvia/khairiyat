package app.khairiyat.sms

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Telephony
import android.telephony.SmsManager
import android.telephony.SmsMessage
import android.telephony.SubscriptionManager
import app.khairiyat.KhairiyatApp
import app.khairiyat.core.ask.TextChannel
import app.khairiyat.core.model.Person
import app.khairiyat.core.model.ReplyLanguage
import app.khairiyat.core.model.Phones
import app.khairiyat.core.sms.Follow
import app.khairiyat.core.sms.SmsProtocol
import app.khairiyat.data.Inbox
import app.khairiyat.service.SharingService
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.map
import java.util.concurrent.atomic.AtomicInteger

enum class Delivery { SENDING, SENT, DELIVERED, FAILED }

/** Sends texts from the chosen SIM and follows each one until it is delivered. */
class SmsSender(private val context: Context, private val log: app.khairiyat.core.respond.RateLog, private val simId: () -> Int) {
    private val nextId = AtomicInteger(1)
    private val _status = MutableStateFlow<Map<String, Delivery>>(emptyMap())
    /** Keyed by the tag passed to [send], e.g. "help:noor". */
    val status: StateFlow<Map<String, Delivery>> = _status.asStateFlow()

    @Suppress("DEPRECATION")
    private fun manager(): SmsManager {
        val id = simId()
        val chosen = id >= 0 && id != SubscriptionManager.INVALID_SUBSCRIPTION_ID
        // Before Android 12 SmsManager is not a system service: use the old static getters.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return if (chosen) SmsManager.getSmsManagerForSubscriptionId(id) else SmsManager.getDefault()
        }
        val base = context.getSystemService(SmsManager::class.java)
        return if (chosen) base.createForSubscriptionId(id) else base
    }

    private fun pi(action: String, tag: String) = PendingIntent.getBroadcast(
        context, nextId.getAndIncrement(),
        Intent(context, SmsStatusReceiver::class.java).setAction(action).putExtra("tag", tag),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT,
    )

    /**
     * Sends [body]. [optional] texts (follow updates) are skipped, returning false, once this phone has sent
     * [BUDGET] texts in 30 minutes: Android stops apps at about 30 and asks the user to allow more, which nobody
     * sees mid-follow. Answers and help always go.
     */
    fun send(to: String, body: String, tag: String? = null, optional: Boolean = false): Boolean {
        val sms = manager()
        val parts = sms.divideMessage(body)
        val now = java.time.Instant.now()
        if (optional && log.times("sms", WINDOW, now).size + parts.size > BUDGET) return false
        repeat(parts.size) { log.add("sms", now) }
        val t = tag ?: "msg:${nextId.get()}"
        _status.value = _status.value + (t to Delivery.SENDING)
        fun pi(action: String) = pi(action, t)
        val sent = ArrayList(parts.map { pi(ACTION_SENT) })
        val delivered = ArrayList(parts.map { pi(ACTION_DELIVERED) })
        if (parts.size == 1) sms.sendTextMessage(to, null, body, sent[0], delivered[0])
        else sms.sendMultipartTextMessage(to, null, parts, sent, delivered)
        return true
    }

    /** A silent follow text to Khairiyat's port: never shown in Messages, never buzzes. */
    fun sendFollow(to: String, msg: Follow.Msg, tag: String) {
        _status.value = _status.value + (tag to Delivery.SENDING)
        // Debug only: emulators pass messages to each other by bare port ("5556"), not by full number.
        val dest = if (app.khairiyat.BuildConfig.DEBUG) EMULATOR.matchEntire(to)?.groupValues?.get(1) ?: to else to
        runCatching {
            manager().sendDataMessage(dest, null, Follow.PORT, Follow.encode(msg), pi(ACTION_SENT, tag), pi(ACTION_DELIVERED, tag))
        }.onFailure { onStatus(tag, Delivery.FAILED) }
    }

    /** Clears a tag before it is reused, so a new ask never shows the last one's "Delivered". */
    fun forget(tag: String) { _status.value = _status.value - tag }

    internal fun onStatus(tag: String, s: Delivery) {
        val old = _status.value[tag]
        if (old == Delivery.DELIVERED || (old == Delivery.FAILED && s != Delivery.DELIVERED)) return
        _status.value = _status.value + (tag to s)
    }

    companion object {
        private val EMULATOR = Regex("""\+1555521(55\d\d)""")
        private val WINDOW: java.time.Duration = java.time.Duration.ofMinutes(30)
        /** Of Android's ~30 per 30 minutes, the rest is kept for answers and help. */
        private const val BUDGET = 24
        const val ACTION_SENT = "app.khairiyat.SMS_SENT"
        const val ACTION_DELIVERED = "app.khairiyat.SMS_DELIVERED"
    }
}

class SmsStatusReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val tag = intent.getStringExtra("tag") ?: return
        val sender = (context.applicationContext as KhairiyatApp).graph.smsSender
        val s = when (intent.action) {
            SmsSender.ACTION_SENT -> if (resultCode == Activity.RESULT_OK) Delivery.SENT else Delivery.FAILED
            SmsSender.ACTION_DELIVERED -> if (resultCode == Activity.RESULT_OK) Delivery.DELIVERED else Delivery.FAILED
            else -> return
        }
        sender.onStatus(tag, s)
    }
}

/**
 * Every incoming text passes through here. Requests ("Location 4821") go to the Sharing service
 * on Mum's phone; Khairiyat replies go to the inbox on yours. Other texts are left alone.
 */
class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        // Long texts arrive in parts: join them per sender.
        messages.groupBy { it.originatingAddress ?: "" }.forEach { (from, parts) ->
            val body = parts.joinToString("") { it.messageBody ?: "" }
            if (from.isEmpty()) return@forEach
            val app = context.applicationContext as KhairiyatApp
            when {
                SmsProtocol.isRequest(body) || SmsProtocol.isStop(body) -> SharingService.handleTextRequest(context, from, body)
                else -> SmsProtocol.parse(body)?.let { app.graph.onKhairiyatText(from, it) }
            }
        }
    }
}

/** Silent follow texts (see [Follow]) to this app's port. */
class FollowReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != "android.intent.action.DATA_SMS_RECEIVED") return
        @Suppress("DEPRECATION")
        val pdus = intent.extras?.get("pdus") as? Array<*> ?: return
        val format = intent.getStringExtra("format")
        pdus.forEach { pdu ->
            val m = SmsMessage.createFromPdu(pdu as ByteArray, format) ?: return@forEach
            val from = m.originatingAddress ?: return@forEach
            val msg = m.userData?.let(Follow::decode) ?: return@forEach
            (context.applicationContext as KhairiyatApp).graph.onFollowText(from, msg)
        }
    }
}

/** [TextChannel] for the ask coordinator. */
class AndroidTextChannel(
    private val sender: SmsSender,
    private val inbox: Inbox,
    private val language: () -> ReplyLanguage,
) : TextChannel {
    override suspend fun sendRequest(person: Person, follow: Boolean, plain: Boolean) {
        sender.send(person.phone, SmsProtocol.requestText(language(), follow, plain), tag = "ask:${person.id}")
    }

    override suspend fun sendStop(person: Person, plain: Boolean) {
        if (plain) { sender.send(person.phone, SmsProtocol.stopText(language()), tag = "stoptext:${person.id}"); return }
        val tag = "stop:${person.id}:${System.currentTimeMillis()}"
        sender.sendFollow(person.phone, Follow.Stop, tag)
        // Not through in a minute: their network drops silent texts, so say it in a normal one.
        val ok = withTimeoutOrNull(60_000) { sender.status.first { it[tag] == Delivery.DELIVERED || it[tag] == Delivery.FAILED }[tag] }
        if (ok != Delivery.DELIVERED) sender.send(person.phone, SmsProtocol.stopText(language()), tag = "stoptext:${person.id}")
    }

    override fun replies(person: Person): Flow<SmsProtocol.Reply> =
        inbox.replies.filter { (from, _) -> Phones.same(from, person.phone) }.map { it.second }

    override fun follow(person: Person): Flow<Follow.Msg> =
        inbox.follow.filter { (from, _) -> Phones.same(from, person.phone) }.map { it.second }
}

/** A SIM in the phone, for "Send from": shown as SIM 1 or SIM 2 by its slot. */
data class Sim(val id: Int, val slot: Int)

fun listSims(context: Context): List<Sim> = runCatching {
    val sm = context.getSystemService(SubscriptionManager::class.java)
    @Suppress("MissingPermission")
    sm.activeSubscriptionInfoList.orEmpty().map { Sim(it.subscriptionId, it.simSlotIndex + 1) }.sortedBy { it.slot }
}.getOrDefault(emptyList())
