package id.polinema.lms.core.scraper

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import id.polinema.lms.core.model.ChatConversation
import id.polinema.lms.core.model.ChatConversationType
import id.polinema.lms.core.model.ChatMember
import id.polinema.lms.core.model.ChatMessage
import id.polinema.lms.core.network.SessionCoordinator
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import org.jsoup.Jsoup
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

data class ChatConversationsResult(
    val currentUserId: Long,
    val conversations: List<ChatConversation>,
)

data class ChatMessagesResult(
    val currentUserId: Long,
    val messages: List<ChatMessage>,
)

class MoodleChatScraper(
    private val coordinator: SessionCoordinator,
    private val moodleBaseUrl: String = SpadaScraper.MOODLE_BASE_URL,
) {
    private data class AjaxContext(val sesskey: String, val userId: Long)
    @Volatile
    private var cachedCtx: AjaxContext? = null
    private val json = Json { ignoreUnknownKeys = true }

    fun clearCache() {
        cachedCtx = null
    }

    private suspend fun resolveContext(forceRefresh: Boolean = false): AjaxContext {
        if (!forceRefresh) cachedCtx?.let { return it }
        val html = coordinator.fetchMoodleHtml("${moodleBaseUrl}my/")
        val sesskey = Regex(""""sesskey"\s*:\s*"([^"]+)"""").find(html)?.groupValues?.getOrNull(1).orEmpty()
        val userId = extractUserId(html)
        if (sesskey.isBlank() || userId <= 0L) {
            throw IllegalStateException("Gagal membaca sesi pesan Moodle.")
        }
        return AjaxContext(sesskey, userId).also { cachedCtx = it }
    }

    private suspend fun callAjax(
        methodName: String,
        buildArgs: (Long) -> JsonObject,
        allowRetry: Boolean = true,
        /** false untuk mengirim: jawaban yang tidak terbaca belum tentu berarti gagal. */
        retryUnreadable: Boolean = true,
    ): Pair<Long, JsonObject> {
        val ctx = resolveContext(!allowRetry)
        val url = "${moodleBaseUrl}lib/ajax/service.php?sesskey=${
            URLEncoder.encode(ctx.sesskey, StandardCharsets.UTF_8.name())
        }&info=${URLEncoder.encode(methodName, StandardCharsets.UTF_8.name())}"

        val payload = buildJsonArray {
            add(
                buildJsonObject {
                    put("index", 0)
                    put("methodname", methodName)
                    put("args", buildArgs(ctx.userId))
                },
            )
        }.toString()

        val res = coordinator.postMoodleJson(
            url = url,
            jsonBody = payload,
            headers = mapOf("Referer" to "${moodleBaseUrl}my/"),
        )
        if (res.code == 429 || res.code in 500..599) throw MoodleServerBusyException(res.code)
        if (!res.isSuccessful) error("Moodle menolak permintaan pesan (HTTP ${res.code}).")

        val arr = runCatching { json.parseToJsonElement(res.body).jsonArray }.getOrElse {
            if (!retryUnreadable) error(UNCERTAIN_SEND)
            if (allowRetry) {
                cachedCtx = null
                coordinator.refreshSpadaAndMoodle()
                return callAjax(methodName, buildArgs, allowRetry = false)
            }
            error("Jawaban Moodle tidak bisa dibaca. Coba lagi.")
        }

        val first = arr.firstOrNull()?.jsonObject ?: error(if (retryUnreadable) "Jawaban Moodle kosong. Coba lagi." else UNCERTAIN_SEND)
        val hasErr = first["error"]?.jsonPrimitive?.booleanOrNull == true
        if (hasErr) {
            val exc = first["exception"]?.jsonObject
            val code = exc?.get("errorcode")?.jsonPrimitive?.content.orEmpty()
            if (allowRetry && (code == "invalidsesskey" || code == "servicerequireslogin")) {
                cachedCtx = null
                coordinator.refreshSpadaAndMoodle()
                return callAjax(methodName, buildArgs, allowRetry = false, retryUnreadable = retryUnreadable)
            }
            error(exc?.get("message")?.jsonPrimitive?.content ?: "Moodle menolak permintaan ini.")
        }
        val dataEl = first["data"]
        val obj = when (dataEl) {
            is JsonObject -> dataEl
            is JsonArray -> buildJsonObject { put("items", dataEl) }
            else -> buildJsonObject {}
        }
        return ctx.userId to obj
    }

    suspend fun fetchConversations(skip: Int = 0): ChatConversationsResult = withContext(Dispatchers.Default) {
        val (userId, data) = callAjax("core_message_get_conversations", { uid ->
            buildJsonObject {
                put("userid", uid)
                put("limitfrom", skip)
                put("limitnum", CONVERSATION_PAGE)
                put("type", JsonPrimitive(null as String?))
                put("favourites", JsonPrimitive(null as String?))
                put("mergeself", true)
            }
        })

        val list = (data["conversations"] as? JsonArray).orEmpty().mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val id = obj["id"]?.jsonPrimitive?.longOrNull ?: return@mapNotNull null
            val typeNum = obj["type"]?.jsonPrimitive?.intOrNull ?: 1
            val type = when (typeNum) {
                2 -> ChatConversationType.GROUP
                3 -> ChatConversationType.SELF
                else -> ChatConversationType.PRIVATE
            }
            val members = (obj["members"] as? JsonArray).orEmpty().mapNotNull { mEl ->
                val mObj = mEl as? JsonObject ?: return@mapNotNull null
                val mId = mObj["id"]?.jsonPrimitive?.longOrNull ?: return@mapNotNull null
                ChatMember(
                    id = mId,
                    fullname = mObj["fullname"]?.jsonPrimitive?.content?.trim().orEmpty().ifBlank { "Pengguna" },
                    isOnline = mObj["isonline"]?.jsonPrimitive?.booleanOrNull ?: false,
                )
            }
            val other = members.firstOrNull { it.id != userId } ?: members.firstOrNull()
            val name = obj["name"]?.jsonPrimitive?.content?.trim()?.takeIf(String::isNotBlank)
                ?: if (type == ChatConversationType.SELF) "Catatan Pribadi" else other?.fullname ?: "Percakapan #$id"

            val rawLast = (obj["messages"] as? JsonArray)?.firstOrNull() as? JsonObject
            val lastMessage = rawLast?.let { m ->
                val rawText = m["text"]?.jsonPrimitive?.content.orEmpty()
                ChatMessage(
                    id = m["id"]?.jsonPrimitive?.longOrNull ?: 0L,
                    userIdFrom = m["useridfrom"]?.jsonPrimitive?.longOrNull ?: 0L,
                    textHtml = MoodleUrlSecurity.sanitizeHtml(rawText),
                    textPlain = MoodleUrlSecurity.htmlToReadableText(rawText),
                    timeCreated = m["timecreated"]?.jsonPrimitive?.longOrNull ?: 0L,
                )
            }

            ChatConversation(
                id = id,
                name = name,
                type = type,
                unreadCount = obj["unreadcount"]?.jsonPrimitive?.intOrNull ?: 0,
                isMuted = obj["ismuted"]?.jsonPrimitive?.booleanOrNull ?: false,
                members = members,
                lastMessage = lastMessage,
            )
        }
        ChatConversationsResult(userId, list)
    }

    /** @param skip jumlah pesan terbaru yang sudah dimiliki; dipakai untuk memuat pesan yang lebih lama. */
    suspend fun fetchMessages(convId: Long, skip: Int = 0): ChatMessagesResult = withContext(Dispatchers.Default) {
        val (userId, data) = callAjax("core_message_get_conversation_messages", { uid ->
            buildJsonObject {
                put("currentuserid", uid)
                put("convid", convId)
                put("limitfrom", skip)
                put("limitnum", MESSAGE_PAGE)
                put("newest", true)
            }
        })
        val names = (data["members"] as? JsonArray).orEmpty().mapNotNull { el ->
            val member = el as? JsonObject ?: return@mapNotNull null
            val id = member["id"]?.jsonPrimitive?.longOrNull ?: return@mapNotNull null
            member["fullname"]?.jsonPrimitive?.content?.trim()?.takeIf(String::isNotBlank)?.let { id to it }
        }.toMap()
        val msgs = (data["messages"] as? JsonArray).orEmpty().mapNotNull { el ->
            val m = el as? JsonObject ?: return@mapNotNull null
            val rawText = m["text"]?.jsonPrimitive?.content.orEmpty()
            val sender = m["useridfrom"]?.jsonPrimitive?.longOrNull ?: 0L
            ChatMessage(
                id = m["id"]?.jsonPrimitive?.longOrNull ?: return@mapNotNull null,
                userIdFrom = sender,
                senderName = names[sender],
                textHtml = MoodleUrlSecurity.sanitizeHtml(rawText),
                textPlain = MoodleUrlSecurity.htmlToReadableText(rawText),
                timeCreated = m["timecreated"]?.jsonPrimitive?.longOrNull ?: 0L,
            )
        }.sortedWith(compareBy<ChatMessage>({ it.timeCreated }, { it.id }))
        ChatMessagesResult(userId, msgs)
    }

    suspend fun sendMessage(convId: Long, text: String): ChatMessage = withContext(Dispatchers.Default) {
        val trimmed = text.trim()
        require(trimmed.isNotEmpty()) { "Pesan tidak boleh kosong." }
        val (userId, data) = callAjax("core_message_send_messages_to_conversation", {
            buildJsonObject {
                put("conversationid", convId)
                put(
                    "messages",
                    buildJsonArray {
                        add(buildJsonObject { put("text", trimmed); put("textformat", 2) })
                    },
                )
            }
        }, retryUnreadable = false)
        val sent = (data["items"] as? JsonArray)?.firstOrNull() as? JsonObject
        val raw = sent?.get("text")?.jsonPrimitive?.content ?: trimmed
        ChatMessage(
            id = sent?.get("id")?.jsonPrimitive?.longOrNull ?: System.currentTimeMillis(),
            userIdFrom = sent?.get("useridfrom")?.jsonPrimitive?.longOrNull ?: userId,
            textHtml = MoodleUrlSecurity.sanitizeHtml(raw),
            textPlain = MoodleUrlSecurity.htmlToReadableText(raw),
            timeCreated = sent?.get("timecreated")?.jsonPrimitive?.longOrNull ?: (System.currentTimeMillis() / 1000L),
        )
    }

    suspend fun markAsRead(convId: Long) = withContext(Dispatchers.Default) {
        callAjax("core_message_mark_all_conversation_messages_as_read", { uid ->
            buildJsonObject {
                put("userid", uid)
                put("conversationid", convId)
            }
        })
    }

    companion object {
        const val MESSAGE_PAGE = 50
        const val CONVERSATION_PAGE = 40
        private const val UNCERTAIN_SEND =
            "Moodle tidak memberi jawaban yang jelas. Muat ulang percakapan untuk memastikan pesan sudah terkirim sebelum mengirim lagi."

        private fun extractUserId(html: String): Long {
            val doc = Jsoup.parse(html)
            val candidates = listOfNotNull(
                doc.selectFirst("#nav-notification-popover-container")?.attr("data-userid"),
                doc.selectFirst("[data-userid]")?.attr("data-userid"),
                doc.selectFirst(".usermenu a[href*=user/profile.php?id=]")?.attr("href")
                    ?.let { Regex("""[?&]id=(\d+)""").find(it)?.groupValues?.getOrNull(1) },
                Regex("""data-userid="(\d+)"""").find(html)?.groupValues?.getOrNull(1),
            )
            return candidates.firstNotNullOfOrNull { it.toLongOrNull()?.takeIf { id -> id > 0L } } ?: 0L
        }
    }
}
