package id.polinema.lms.feature.chat

import kotlinx.coroutines.launch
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

    /** Poin 22: pengguna pindah percakapan dan mengetik lagi selagi pesan dikirim. */
    @Test
    fun sentMessageStaysInItsOwnConversation() = runTest {
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val vm = ChatThreadController(
            loadMessages = { 1L to emptyList<ChatMessage>() },
            send = { conv, text -> gate.await(); ChatMessage(9L, 1L, "$conv:$text", "$conv:$text", 100L) },
            markRead = {},
        )
        vm.load(10L)
        vm.updateDraft("untuk 10")
        val sending = launch { vm.sendCurrentDraft(10L) }
        testScheduler.runCurrent()
        vm.load(20L)
        assertEquals(false, vm.state.value.isSending)
        vm.updateDraft("untuk 20")
        gate.complete(Unit)
        sending.join()

        assertEquals(emptyList<ChatMessage>(), vm.state.value.messages)
        assertEquals("untuk 20", vm.state.value.draftText)
        vm.load(10L)
        assertEquals("", vm.state.value.draftText)
    }

    @Test
    fun textTypedWhileSendingIsKept() = runTest {
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val vm = ChatThreadController(
            loadMessages = { 1L to emptyList<ChatMessage>() },
            send = { _, text -> gate.await(); ChatMessage(9L, 1L, text, text, 100L) },
            markRead = {},
        )
        vm.load(10L)
        vm.updateDraft("pertama")
        val sending = launch { vm.sendCurrentDraft(10L) }
        testScheduler.runCurrent()
        vm.updateDraft("kedua")
        gate.complete(Unit)
        sending.join()
        assertEquals(listOf("pertama"), vm.state.value.messages.map { it.textPlain })
        assertEquals("kedua", vm.state.value.draftText)
    }

    /** Poin 84 */
    @Test
    fun olderMessagesAreAddedInFrontWithoutDuplicates() = runTest {
        val all = (1L..70L).map { ChatMessage(it, 2L, "m$it", "m$it", it) }
        val vm = ChatThreadController(
            loadMessages = { 1L to all.takeLast(50) },
            send = { _, _ -> error("-") },
            markRead = {},
            loadOlder = { _, skip -> all.dropLast(skip).takeLast(50) },
        )
        vm.load(10L)
        assertEquals(true, vm.state.value.canLoadOlder)
        vm.loadOlderMessages()
        assertEquals((1L..70L).toList(), vm.state.value.messages.map { it.id })
        assertEquals(false, vm.state.value.canLoadOlder)
    }
}
