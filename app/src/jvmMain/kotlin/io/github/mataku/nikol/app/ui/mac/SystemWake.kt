package io.github.mataku.nikol.app.ui.mac

import java.awt.Desktop
import java.awt.desktop.SystemEventListener
import java.awt.desktop.SystemSleepEvent
import java.awt.desktop.SystemSleepListener

/** Calls [onWake] when the Mac wakes from sleep, from a thread of the toolkit's; nothing where the system does not tell. */
fun onSystemWake(onWake: () -> Unit) {
  if (!Desktop.isDesktopSupported()) return
  val desktop = Desktop.getDesktop()
  if (!desktop.isSupported(Desktop.Action.APP_EVENT_SYSTEM_SLEEP)) return
  val listener: SystemEventListener = object : SystemSleepListener {
    override fun systemAboutToSleep(e: SystemSleepEvent) = Unit

    override fun systemAwoke(e: SystemSleepEvent) = onWake()
  }
  desktop.addAppEventListener(listener)
}
