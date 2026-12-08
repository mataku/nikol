package io.github.mataku.nikol.settings.core.notice

// Declaration order is urgency, most urgent first, so that min() picks the sound to play.
enum class NoticeKind { BLOCKED, ERROR, DONE }
