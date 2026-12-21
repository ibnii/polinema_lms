package id.polinema.lms.feature.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import id.polinema.lms.AppContainer
import id.polinema.lms.core.database.PageCache
import id.polinema.lms.core.model.ChatConversation
import id.polinema.lms.core.model.ChatMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class ChatThreadUiState(
    val isLoading: Boolean = false,
    val isSending: Boolean = false,
    val currentUserId: Long = 0L,
    val messages: List<ChatMessage> = emptyList(),
    val draftText: String = "",
    val errorMessage: String? = null,
)

class ChatThreadController(
    private val loadMessages: suspend (Long) -> Pair<Long, List<ChatMessage>>,
    private val send: suspend (Long, String) -> ChatMessage,
    private val markRead: suspend (Long) -> Unit,
    /** Pesan tersimpan, ditampilkan selagi [loadMessages] berjalan. */
    private val readCached: suspend (Long) -> Pair<Long, List<ChatMessage>>? = { null },
    private val writeCache: suspend (Long, Pair<Long, List<ChatMessage>>) -> Unit = { _, _ -> },
) {
    private val _state = MutableStateFlow(ChatThreadUiState())
    val state: StateFlow<ChatThreadUiState> = _state.asStateFlow()

    private val draftByConv = mutableMapOf<Long, String>()
    private var activeConvId: Long? = null

    /** Pesan yang terkirim selagi daftar dimuat; belum tentu ikut dalam respons yang sedang berjalan. */
    private val sentWhileLoading = mutableListOf<ChatMessage>()

    suspend fun load(convId: Long) {
        activeConvId = convId
        _state.value = ChatThreadUiState(
            isLoading = true,
            draftText = draftByConv[convId].orEmpty(),
        )
        sentWhileLoading.clear()
        readCached(convId)?.let { (uid, msgs) ->
            if (activeConvId == convId) _state.value = _state.value.copy(currentUserId = uid, messages = msgs)
        }
        runCatching { loadMessages(convId) }
            .onSuccess { (uid, msgs) ->
                if (activeConvId == convId) {
                    val ids = msgs.mapTo(HashSet()) { it.id }
                    val merged = msgs + sentWhileLoading.filter { it.id !in ids }
                    _state.value = _state.value.copy(isLoading = false, currentUserId = uid, messages = merged)
                }
                writeCache(convId, uid to msgs)
                runCatching { markRead(convId) }
            }
            .onFailure { err ->
                if (activeConvId == convId) {
                    _state.value = _state.value.copy(isLoading = false, errorMessage = err.message ?: "Gagal memuat pesan.")
                }
            }
    }

    fun updateDraft(text: String) {
        activeConvId?.let { draftByConv[it] = text }
        _state.value = _state.value.copy(draftText = text, errorMessage = null)
    }

    suspend fun sendCurrentDraft(convId: Long) {
        val text = _state.value.draftText.trim()
        if (text.isEmpty() || _state.value.isSending) return
        _state.value = _state.value.copy(isSending = true, errorMessage = null)
        runCatching { send(convId, text) }
            .onSuccess { msg ->
                draftByConv.remove(convId)
                if (_state.value.isLoading) sentWhileLoading += msg
                _state.value = _state.value.copy(
                    isSending = false,
                    draftText = "",
                    messages = _state.value.messages + msg,
                )
            }
            .onFailure { err ->
                _state.value = _state.value.copy(
                    isSending = false,
                    errorMessage = err.message ?: "Gagal mengirim pesan. Draf pesan tetap disimpan.",
                )
            }
    }
}

data class ChatListUiState(
    val isLoading: Boolean = true,
    val conversations: List<ChatConversation> = emptyList(),
    val errorMessage: String? = null,
)

class ChatViewModel(
    private val container: AppContainer,
) : ViewModel() {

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
        writeCache = { convId, thread -> pageCache.put(PageCache.thread(convId), thread) },
    )
    val threadState: StateFlow<ChatThreadUiState> = threadController.state

    fun loadConversations() {
        _listState.value = _listState.value.copy(isLoading = true, errorMessage = null)
        viewModelScope.launch {
            if (_listState.value.conversations.isEmpty()) {
                pageCache.get<List<ChatConversation>>(PageCache.CONVERSATIONS)
                    ?.let { cached -> _listState.value = _listState.value.copy(conversations = cached) }
            }
            runCatching { container.moodleChatScraper.fetchConversations() }
                .onSuccess { res ->
                    _listState.value = ChatListUiState(isLoading = false, conversations = res.conversations)
                    pageCache.put(PageCache.CONVERSATIONS, res.conversations)
                }
                .onFailure { err ->
                    _listState.value = _listState.value.copy(
                        isLoading = false,
                        errorMessage = err.message ?: "Gagal memuat percakapan Moodle.",
                    )
                }
        }
    }

    fun loadThread(convId: Long) {
        viewModelScope.launch { threadController.load(convId) }
    }

    fun updateDraft(text: String) = threadController.updateDraft(text)

    fun sendDraft(convId: Long) {
        viewModelScope.launch { threadController.sendCurrentDraft(convId) }
    }
}
