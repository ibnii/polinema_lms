package id.polinema.lms.feature.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import id.polinema.lms.AppContainer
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
) {
    private val _state = MutableStateFlow(ChatThreadUiState())
    val state: StateFlow<ChatThreadUiState> = _state.asStateFlow()

    private val draftByConv = mutableMapOf<Long, String>()
    private var activeConvId: Long? = null

    suspend fun load(convId: Long) {
        activeConvId = convId
        _state.value = ChatThreadUiState(
            isLoading = true,
            draftText = draftByConv[convId].orEmpty(),
        )
        runCatching { loadMessages(convId) }
            .onSuccess { (uid, msgs) ->
                if (activeConvId == convId) {
                    _state.value = _state.value.copy(isLoading = false, currentUserId = uid, messages = msgs)
                }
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

    private val threadController = ChatThreadController(
        loadMessages = { convId ->
            val res = container.moodleChatScraper.fetchMessages(convId)
            res.currentUserId to res.messages
        },
        send = { convId, text -> container.moodleChatScraper.sendMessage(convId, text) },
        markRead = { convId -> container.moodleChatScraper.markAsRead(convId) },
    )
    val threadState: StateFlow<ChatThreadUiState> = threadController.state

    fun loadConversations() {
        _listState.value = _listState.value.copy(isLoading = true, errorMessage = null)
        viewModelScope.launch {
            runCatching { container.moodleChatScraper.fetchConversations() }
                .onSuccess { res ->
                    _listState.value = ChatListUiState(isLoading = false, conversations = res.conversations)
                }
                .onFailure { err ->
                    _listState.value = ChatListUiState(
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
