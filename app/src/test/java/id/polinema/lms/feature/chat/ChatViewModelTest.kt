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
}
