package io.github.mataku.nikol.terminal.protocol

/** libghostty-vt's number for a program status report (OSC 7501) that clears the program's status. */
const val STATUS_STATE_CLEAR = 5

/**
 * Whether a program status report counts, by the rule the app and the terminal server share.
 * Any output can carry a report, such as a file shown with cat or a server's over ssh, so one is taken only while a program other than the shell is in front.
 * A clear only removes, so it is taken from anyone.
 */
fun takesStatus(clears: Boolean, shellInFront: Boolean): Boolean = clears || !shellInFront
