package io.github.shikhasp.netra.feature.assistant

/** One question and its answer on the Ask Netra screen. [answer] is null while Netra is still working on it. */
data class ChatTurn(val id: Long, val question: String, val answer: String?)
