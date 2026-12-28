package io.github.mataku.nikol.platform.file

internal object LinuxFilePlatform : FilePlatform {
  // O_RDONLY, O_NONBLOCK, O_NOFOLLOW and O_CLOEXEC on x86-64.
  override val untrustedReadFlags = 0 or 0x800 or 0x20000 or 0x80000
  override val linkedReadFlags = 0 or 0x800 or 0x80000
}
