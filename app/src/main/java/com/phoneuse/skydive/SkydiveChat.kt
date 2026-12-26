package com.phoneuse.skydive

import com.phoneuse.app.ConversationStart
import com.phoneuse.chat.Attachment
import com.phoneuse.chat.ChatRepository
import com.phoneuse.chat.MessageRole
import com.phoneuse.chat.ReplyExtras
import com.phoneuse.chat.StepLog
import com.phoneuse.i18n.tr
import com.phoneuse.log.AppLog as Log
import com.phoneuse.ui.chat.ChatRunner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** One live session at a time, as the chat drives it ([SkydiveRuntime]; tests use a fake). */
internal interface LiveSession {
    val progress: StateFlow<SessionProgress?>

    /** Why a session cannot start now, or null. */
    fun blocker(): String?

    /** Runs a session to its end. An empty [goal] waits for spoken instructions. */
    suspend fun run(goal: String): SessionResult
    fun followUp(text: String)
    fun stop()
}

/**
 * A Skydive session as part of a conversation: the request is a user message, and what Skydive answered and did
 * since the last typed message becomes one reply. Main thread.
 */
internal class SkydiveChat(
    private val chats: ChatRepository,
    private val session: LiveSession,
    private val scope: CoroutineScope,
) {
    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running.asStateFlow()
    private val _activeConversation = MutableStateFlow<Long?>(null)
    val activeConversation: StateFlow<Long?> = _activeConversation.asStateFlow()
    private val _streamingText = MutableStateFlow("")
    val streamingText: StateFlow<String> = _streamingText.asStateFlow()
    private val _liveSteps = MutableStateFlow<List<StepLog>>(emptyList())
    val liveSteps: StateFlow<List<StepLog>> = _liveSteps.asStateFlow()

    /** Keeps the stored messages in order: request, reply so far, next request. */
    private val writing = Mutex()
    private var stopped = false

    // How much of the session's replies and steps is already stored.
    private var storedReplies = 0
    private var storedSteps = 0

    fun start(conversationId: Long?, text: String): Boolean {
        if (_running.value || session.blocker() != null) return false
        _running.value = true
        _activeConversation.value = conversationId
        stopped = false
        storedReplies = 0
        storedSteps = 0
        scope.launch {
            try {
                // Without a typed goal the user speaks to it: the chat shows only that a session began (SkydiveStart).
                val shown = text.ifBlank { SkydiveStart.text() }
                val id = writing.withLock { storeRequest(conversationId, shown) }
                val end = if (stopped) cancelled() else live(text)
                writing.withLock { storeEnd(id, end) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "storing the session failed", e)
                session.stop()
            } finally {
                _running.value = false
                show(null)
            }
        }
        return true
    }

    /** A typed message during the session; false when none is running. */
    fun followUp(text: String): Boolean {
        if (!_running.value || text.isBlank()) return false
        scope.launch {
            writing.withLock {
                val id = _activeConversation.value ?: return@withLock
                try {
                    // Counted in raw steps: the stored list leaves out unsupported inputs, the session's does not.
                    val progress = session.progress.value
                    val replies = progress?.replies.orEmpty().drop(storedReplies)
                    val raw = progress?.steps.orEmpty().drop(storedSteps)
                    val steps = logs(raw)
                    if (replies.isNotEmpty() || steps.isNotEmpty()) storeReply(id, replies, steps)
                    storedReplies += replies.size
                    storedSteps += raw.size
                    chats.addMessage(id, MessageRole.USER, text)
                    show(session.progress.value)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "storing the instruction failed", e)
                }
                session.followUp(text)
            }
        }
        return true
    }

    fun stop() {
        if (!_running.value) return
        stopped = true
        session.stop()
    }

    /** The session was stopped from the bubble; one still being stored then never starts. */
    fun markStopped() {
        stopped = true
    }

    suspend fun stopAndWait() {
        stop()
        _running.first { !it }
    }

    private suspend fun live(goal: String): SessionResult {
        val watch = scope.launch { session.progress.collect(::show) }
        return try {
            session.run(goal)
        } finally {
            watch.cancel()
        }
    }

    private suspend fun storeRequest(conversationId: Long?, text: String): Long {
        val title = Attachment.title(text, emptyList(), TITLE_CHARS)
        val id = conversationId ?: chats.createConversation(title)
        return ConversationStart.storeUserMessage(chats, id, title, text, emptyList(), false).conversationId
            .also { _activeConversation.value = it }
    }

    /** The last reply: what Skydive said with how the session ended under it, or only how it ended. */
    private suspend fun storeEnd(id: Long, end: SessionResult) {
        val replies = end.replies.drop(storedReplies)
        // A finished session needs no note: the reply and its steps say it. Only a failure keeps its reason.
        val done = end.outcome == SessionOutcome.COMPLETED
        val notice = end.summary.takeIf { replies.isNotEmpty() && !done }
        val text = replies.joinToString("\n\n").ifBlank { if (done) tr("Done.", "다 했어요.") else end.summary }
        storeReply(id, replies, logs(end.steps.drop(storedSteps)), notice, text)
    }

    /**
     * What Skydive said, joined by blank lines as the text later runs read, and one by one in [ReplyExtras.spoken] for the chat.
     * Skydive repeats what it read on screen, so later runs of this conversation must treat it as third-party text.
     */
    private suspend fun storeReply(id: Long, replies: List<String>, steps: List<StepLog>, notice: String? = null, text: String = replies.joinToString("\n\n")) =
        chats.addMessage(
            id, MessageRole.ASSISTANT, text, steps,
            extras = ReplyExtras(notice = notice, spoken = replies.filter { it.isNotBlank() }.takeIf { it.size > 1 }.orEmpty()),
            thirdParty = true,
        )

    private fun show(progress: SessionProgress?) {
        val (replies, steps) = unstored(progress)
        _streamingText.value = replies.joinToString("\n\n")
        _liveSteps.value = steps
    }

    private fun unstored(p: SessionProgress?): Pair<List<String>, List<StepLog>> =
        p?.replies.orEmpty().drop(storedReplies) to logs(p?.steps.orEmpty().drop(storedSteps))

    // An input this phone could not perform (a mark without points, an unknown command) did nothing: it is not a step.
    private fun logs(steps: List<PhoneActionStep>) = steps.filter { it.status != "unsupported" }.map { step ->
        StepLog(
            when (step.status) {
                "not_dispatched" -> tr("${step.detail} (not done)", "${step.detail} (실행 안 됨)")
                "outcome_unknown" -> tr("${step.detail} (result unknown)", "${step.detail} (결과 모름)")
                else -> step.detail
            },
        )
    }

    private fun cancelled() = SessionResult(SessionOutcome.CANCELLED, tr("Stopped", "중단했어요"), 0, emptyList())

    private companion object {
        const val TAG = "Skydive"
        const val TITLE_CHARS = 30
    }
}

/** The chat's runner with the bubble's Skydive session beside the normal agent: shown, steered and stopped in its conversation. */
internal class SkydiveChatRunner(
    private val agent: ChatRunner,
    private val live: SkydiveChat,
    scope: CoroutineScope,
) : ChatRunner by agent {
    private class Shown(val running: Boolean, val live: Boolean, val conversation: Long?)

    private var lastLive = false

    private val shown: StateFlow<Shown> = combine(agent.running, agent.activeConversation, live.running, live.activeConversation) { ar, aa, lr, la ->
        // The one that ran last stays the active one, so the chat never jumps when a session ends.
        if (lr) lastLive = true else if (ar) lastLive = false
        Shown(ar || lr, lastLive, if (lastLive) la else aa)
    }.stateIn(scope, SharingStarted.Eagerly, Shown(agent.running.value, false, agent.activeConversation.value))

    override val running = shown.map { it.running }.stateIn(scope, SharingStarted.Eagerly, shown.value.running)
    override val activeConversation = shown.map { it.conversation }.stateIn(scope, SharingStarted.Eagerly, shown.value.conversation)
    override val streamingText = combine(shown, agent.streamingText, live.streamingText) { s, a, l -> if (s.live) l else a }
        .stateIn(scope, SharingStarted.Eagerly, "")
    override val liveSteps = combine(shown, agent.liveSteps, live.liveSteps) { s, a, l -> if (s.live) l else a }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())
    override val liveWebSearch = combine(shown, agent.liveWebSearch) { s, a -> if (s.live) ReplyExtras.NONE else a }
        .stateIn(scope, SharingStarted.Eagerly, ReplyExtras.NONE)

    override fun send(conversationId: Long?, text: String, fromCard: Boolean, attachments: List<Attachment>): Boolean =
        !live.running.value && agent.send(conversationId, text, fromCard, attachments)

    override fun steer(text: String): Boolean = if (live.running.value) live.followUp(text) else agent.steer(text)

    override fun stop() = if (live.running.value) live.stop() else agent.stop()

    override suspend fun stopAndWait() {
        live.stopAndWait()
        agent.stopAndWait()
    }
}
