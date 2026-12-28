package io.github.mataku.nikol.terminal.server

import platform.posix.ENXIO

/**
 * Opens a terminal device with [open], which gives 0 or the system's error, once more when the first try lost the device to another process.
 *
 * Why not leave the failure: when several processes open a terminal device at the same moment, macOS now and then fails one of them with ENXIO though devices are free, about 3 in 10,000 opens with eight processes opening at once on macOS 27, and the tab would not start.
 * The next try gets a device, so one is enough; any other error, such as too many open files, would fail again and is not tried again.
 * Some versions of macOS give the error with its sign turned.
 */
internal inline fun openingTwice(open: () -> Int): Int {
  val first = open()
  return if (first == ENXIO || first == -ENXIO) open() else first
}
