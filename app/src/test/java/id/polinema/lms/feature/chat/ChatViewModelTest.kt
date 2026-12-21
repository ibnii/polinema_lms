package id.polinema.lms.feature.chat

import id.polinema.lms.core.model.ChatMessage
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class ChatViewModelTest {

    @Test
    fun preservesDraftTextWhenSendingMessageFails() = runTest {
        val vm = ChatThreadController(
            loadMessages = { 1L to emptyList<ChatMessage>() },
            send = { _, _ -> throw RuntimeException("Wi-Fi terputus") },
            markRead = {},
        )
        vm.updateDraft("Permisi Pak, izin bertanya")
        vm.sendCurrentDraft(convId = 42L)

        assertEquals("Permisi Pak, izin bertanya", vm.state.value.draftText)
        assertNotNull(vm.state.value.errorMessage)
    }

    @Test
    fun isolatesDraftAndMessagesBetweenDifferentConversations() = runTest {
        val vm = ChatThreadController(
            loadMessages = { convId -> 1L to listOf(ChatMessage(convId, 2L, "msg $convId", "msg $convId", 100L)) },
            send = { _, _ -> throw RuntimeException("offline") },
            markRead = {},
        )
        vm.load(10L)
        vm.updateDraft("Draft untuk 10")
        vm.load(20L)

        assertEquals("", vm.state.value.draftText)
        assertEquals(listOf("msg 20"), vm.state.value.messages.map { it.textPlain })

        vm.load(10L)
        assertEquals("Draft untuk 10", vm.state.value.draftText)
    }

    @Test
    fun showsCachedMessagesWhileLoadingAndKeepsMessageSentMeanwhile() = runTest {
        val old = ChatMessage(1L, 2L, "lama", "lama", 100L)
        val fresh = ChatMessage(2L, 2L, "baru", "baru", 200L)
        val sent = ChatMessage(3L, 1L, "balasan", "balasan", 300L)
        lateinit var vm: ChatThreadController
        var duringLoad = emptyList<String>()
        vm = ChatThreadController(
            loadMessages = {
                duringLoad = vm.state.value.messages.map { it.textPlain }
                vm.updateDraft("balasan")
                vm.sendCurrentDraft(10L)
                1L to listOf(old, fresh)
            },
            send = { _, _ -> sent },
            markRead = {},
            readCached = { 1L to listOf(old) },
        )
        vm.load(10L)
        assertEquals(listOf("lama"), duringLoad)
        assertEquals(listOf("lama", "baru", "balasan"), vm.state.value.messages.map { it.textPlain })
    }
}
