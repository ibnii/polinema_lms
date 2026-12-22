package id.polinema.lms.feature.chat

import androidx.lifecycle.viewModelScope
import id.polinema.lms.AppContainer
import id.polinema.lms.core.database.PageCache
import id.polinema.lms.core.model.ChatConversation
import id.polinema.lms.core.model.ChatMessage
import id.polinema.lms.core.network.UserErrors
import id.polinema.lms.core.scraper.MoodleChatScraper
import id.polinema.lms.feature.navigation.SessionViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ChatThreadUiState(
    val isLoading: Boolean = false,
    val isSending: Boolean = false,
    val currentUserId: Long = 0L,
    val messages: List<ChatMessage> = emptyList(),
    val draftText: String = "",
    val errorMessage: String? = null,
    /** Halaman terakhir penuh, jadi mungkin masih ada pesan yang lebih lama. */
    val canLoadOlder: Boolean = false,
    val isLoadingOlder: Boolean = false,
)

class ChatThreadController(
    private val loadMessages: suspend (Long) -> Pair<Long, List<ChatMessage>>,
    private val send: suspend (Long, String) -> ChatMessage,
    private val markRead: suspend (Long) -> Unit,
    /** Pesan tersimpan, ditampilkan selagi [loadMessages] berjalan. */
    private val readCached: suspend (Long) -> Pair<Long, List<ChatMessage>>? = { null },
    private val writeCache: suspend (Long, Pair<Long, List<ChatMessage>>) -> Unit = { _, _ -> },
    /** Pesan sebelum sekian pesan terbaru yang sudah tampil. */
    private val loadOlder: suspend (convId: Long, skip: Int) -> List<ChatMessage> = { _, _ -> emptyList() },
) {
    private val _state = MutableStateFlow(ChatThreadUiState())
    val state: StateFlow<ChatThreadUiState> = _state.asStateFlow()

    private val draftByConv = mutableMapOf<Long, String>()
    private val sendingConvs = mutableSetOf<Long>()
    private var activeConvId: Long? = null

    /** Pesan yang terkirim selagi daftar dimuat; belum tentu ikut dalam respons yang sedang berjalan. */
    private val sentWhileLoading = mutableListOf<ChatMessage>()

    /** Ubah layar hanya bila [convId] masih percakapan yang terbuka. */
    private fun updateFor(convId: Long, change: (ChatThreadUiState) -> ChatThreadUiState) {
        if (activeConvId == null || activeConvId == convId) _state.update(change)
    }

    suspend fun load(convId: Long) {
        val isReload = activeConvId == convId && _state.value.messages.isNotEmpty()
        activeConvId = convId
        sentWhileLoading.clear()
        if (isReload) {
            _state.update { it.copy(isLoading = true, errorMessage = null) }
        } else {
            _state.value = ChatThreadUiState(
                isLoading = true,
                isSending = convId in sendingConvs,
                draftText = draftByConv[convId].orEmpty(),
            )
            readCached(convId)?.let { (uid, msgs) -> updateFor(convId) { it.copy(currentUserId = uid, messages = msgs) } }
        }
        try {
            val (uid, msgs) = loadMessages(convId)
            val ids = msgs.mapTo(HashSet()) { it.id }
            updateFor(convId) { current ->
                // Pesan lama yang sudah dimuat pengguna tetap ada setelah disegarkan.
                val older = if (msgs.isEmpty()) emptyList() else current.messages.filter { it.id !in ids && it.timeCreated < msgs.first().timeCreated }
                current.copy(
                    isLoading = false,
                    currentUserId = uid,
                    messages = older + msgs + sentWhileLoading.filter { it.id !in ids },
                    canLoadOlder = if (older.isEmpty()) msgs.size >= MoodleChatScraper.MESSAGE_PAGE else current.canLoadOlder,
                )
            }
            writeCache(convId, uid to msgs)
            try {
                markRead(convId)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Tanda terbaca hanya kosmetik; dicoba lagi saat percakapan dibuka berikutnya.
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            updateFor(convId) { it.copy(isLoading = false, errorMessage = UserErrors.message(e, "Gagal memuat pesan.")) }
        }
    }

    suspend fun loadOlderMessages() {
        val convId = activeConvId ?: return
        val current = _state.value
        if (current.isLoadingOlder || !current.canLoadOlder) return
        updateFor(convId) { it.copy(isLoadingOlder = true, errorMessage = null) }
        try {
            val older = loadOlder(convId, current.messages.size)
            updateFor(convId) { state ->
                val ids = state.messages.mapTo(HashSet()) { it.id }
                state.copy(
                    isLoadingOlder = false,
                    messages = older.filter { it.id !in ids } + state.messages,
                    canLoadOlder = older.size >= MoodleChatScraper.MESSAGE_PAGE,
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            updateFor(convId) { it.copy(isLoadingOlder = false, errorMessage = UserErrors.message(e, "Gagal memuat pesan lama.")) }
        }
    }

    fun updateDraft(text: String) {
        activeConvId?.let { draftByConv[it] = text }
        _state.update { it.copy(draftText = text, errorMessage = null) }
    }

    suspend fun sendCurrentDraft(convId: Long) {
        val typed = _state.value.draftText
        val text = typed.trim()
        if (text.isEmpty() || !sendingConvs.add(convId)) return
        updateFor(convId) { it.copy(isSending = true, errorMessage = null) }
        try {
            val msg = send(convId, text)
            // Yang diketik setelah tombol kirim ditekan bukan bagian pesan ini.
            if (draftByConv[convId] == typed) draftByConv.remove(convId)
            updateFor(convId) { state ->
                if (state.isLoading) sentWhileLoading += msg
                state.copy(
                    draftText = if (state.draftText == typed) "" else state.draftText,
                    messages = state.messages.filterNot { it.id == msg.id } + msg,
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            updateFor(convId) { it.copy(errorMessage = UserErrors.message(e, "Gagal mengirim pesan. Draf pesan tetap disimpan.")) }
        } finally {
            sendingConvs.remove(convId)
            updateFor(convId) { it.copy(isSending = false) }
        }
    }
}

data class ChatListUiState(
    val isLoading: Boolean = true,
    val conversations: List<ChatConversation> = emptyList(),
    val errorMessage: String? = null,
    val canLoadMore: Boolean = false,
)

class ChatViewModel(
    private val container: AppContainer,
) : SessionViewModel(container) {

    private val _listState = MutableStateFlow(ChatListUiState())
    val listState: StateFlow<ChatListUiState> = _listState.asStateFlow()

    private val pageCache = container.newPageCache()

    private val threadController = ChatThreadController(
        loadMessages = { convId ->
            val res = container.moodleChatScraper.fetchMessages(convId)
            res.currentUserId to res.messages
        },
        send = { convId, text -> container.moodleChatScraper.sendMessage(convId, text) },
        markRead = { convId -> container.moodleChatScraper.markAsRead(convId) },
        readCached = { convId -> pageCache.get<Pair<Long, List<ChatMessage>>>(PageCache.thread(convId)) },
        loadOlder = { convId, skip -> container.moodleChatScraper.fetchMessages(convId, skip).messages },
        writeCache = { convId, thread -> pageCache.put(PageCache.thread(convId), thread) },
    )
    val threadState: StateFlow<ChatThreadUiState> = threadController.state

    private var listJob: Job? = null

    fun loadConversations() {
        listJob?.cancel()
        _listState.update { it.copy(isLoading = true, errorMessage = null) }
        listJob = viewModelScope.launch {
            if (_listState.value.conversations.isEmpty()) {
                pageCache.get<List<ChatConversation>>(PageCache.CONVERSATIONS)
                    ?.let { cached -> _listState.update { it.copy(conversations = cached) } }
            }
            try {
                val conversations = container.moodleChatScraper.fetchConversations().conversations
                _listState.value = ChatListUiState(
                    isLoading = false,
                    conversations = conversations,
                    canLoadMore = conversations.size >= MoodleChatScraper.CONVERSATION_PAGE,
                )
                pageCache.put(PageCache.CONVERSATIONS, conversations)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _listState.update { it.copy(isLoading = false, errorMessage = UserErrors.message(e, "Gagal memuat percakapan Moodle.")) }
            }
        }
    }

    fun loadMoreConversations() {
        val current = _listState.value
        if (current.isLoading || !current.canLoadMore) return
        _listState.update { it.copy(isLoading = true, errorMessage = null) }
        listJob = viewModelScope.launch {
            try {
                val more = container.moodleChatScraper.fetchConversations(skip = current.conversations.size).conversations
                _listState.update { state ->
                    val ids = state.conversations.mapTo(HashSet()) { it.id }
                    state.copy(
                        isLoading = false,
                        conversations = state.conversations + more.filter { it.id !in ids },
                        canLoadMore = more.size >= MoodleChatScraper.CONVERSATION_PAGE,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _listState.update { it.copy(isLoading = false, errorMessage = UserErrors.message(e, "Gagal memuat percakapan lama.")) }
            }
        }
    }

    fun loadOlderMessages() {
        viewModelScope.launch { threadController.loadOlderMessages() }
    }

    private var threadJob: Job? = null

    fun loadThread(convId: Long) {
        threadJob?.cancel()
        threadJob = viewModelScope.launch { threadController.load(convId) }
    }

    fun updateDraft(text: String) = threadController.updateDraft(text)

    fun sendDraft(convId: Long) {
        viewModelScope.launch { threadController.sendCurrentDraft(convId) }
    }
}
