#pragma once

// The calls below are variadic, take structs Kotlin/Native cannot build, or need CMSG macros, so they are written in C.
// What the systems answer with other calls altogether is in macos.def and linux.def.

// Linux has no such setting; the server ignores SIGPIPE as a whole on both.
static inline void nikol_no_sigpipe(int fd) {
#ifdef F_SETNOSIGPIPE
  fcntl(fd, F_SETNOSIGPIPE, 1);
#endif
}

static inline int nikol_openpty(int *master, int *slave, char *name, unsigned short cols, unsigned short rows) {
  struct winsize size = { rows, cols, 0, 0 };
  if (openpty(master, slave, name, NULL, &size) == 0) return 0;
  // The error is the result, read here: read from Kotlin, the runtime's own calls could have set errno in between, and a failure that read as 0 would pass for an open, with descriptors nothing wrote.
  return errno != 0 ? errno : EIO;
}

static inline int nikol_set_window_size(int fd, unsigned short cols, unsigned short rows) {
  struct winsize size = { rows, cols, 0, 0 };
  return ioctl(fd, TIOCSWINSZ, &size);
}

static inline int nikol_socketpair(int *pair) {
  if (socketpair(AF_UNIX, SOCK_STREAM, 0, pair) != 0) return -1;
  int size = 1 << 20;
  for (int i = 0; i < 2; i++) {
    fcntl(pair[i], F_SETFD, FD_CLOEXEC);
    nikol_no_sigpipe(pair[i]);
    setsockopt(pair[i], SOL_SOCKET, SO_SNDBUF, &size, sizeof size);
    setsockopt(pair[i], SOL_SOCKET, SO_RCVBUF, &size, sizeof size);
  }
  return 0;
}

static inline int nikol_send(int socket, const void *data, size_t length, int fd) {
  size_t sent = 0;
  while (sent < length) {
    struct iovec part = { (char *)data + sent, length - sent };
    union { struct cmsghdr header; char space[CMSG_SPACE(sizeof(int))]; } control;
    struct msghdr message = { 0 };
    message.msg_iov = &part;
    message.msg_iovlen = 1;
    if (fd >= 0 && sent == 0) {
      message.msg_control = control.space;
      message.msg_controllen = sizeof(control.space);
      struct cmsghdr *header = CMSG_FIRSTHDR(&message);
      header->cmsg_level = SOL_SOCKET;
      header->cmsg_type = SCM_RIGHTS;
      header->cmsg_len = CMSG_LEN(sizeof(int));
      *(int *)CMSG_DATA(header) = fd;
    }
    ssize_t count = sendmsg(socket, &message, 0);
    if (count < 0) {
      if (errno == EINTR) continue;
      return -1;
    }
    sent += (size_t)count;
  }
  return 0;
}

static inline int nikol_exit_code(int status) {
  return WIFSIGNALED(status) ? 128 + WTERMSIG(status) : WEXITSTATUS(status);
}

// Here, since flock is also the name of a struct, which hides the call from Kotlin on Linux.
static inline int nikol_try_lock(int fd) {
  return flock(fd, LOCK_EX | LOCK_NB);
}

static inline void nikol_ignore_sigpipe(void) {
  signal(SIGPIPE, SIG_IGN);
}

// Listens at path, which only this user may connect to; returns -1 when the path is too long or taken.
static inline int nikol_listen(const char *path) {
  struct sockaddr_un address;
  memset(&address, 0, sizeof address);
  address.sun_family = AF_UNIX;
  if (strlen(path) >= sizeof address.sun_path) return -1;
  strcpy(address.sun_path, path);
  int fd = socket(AF_UNIX, SOCK_STREAM, 0);
  if (fd < 0) return -1;
  fcntl(fd, F_SETFD, FD_CLOEXEC);
  unlink(path);
  mode_t old = umask(0077);
  int bound = bind(fd, (struct sockaddr *)&address, sizeof address);
  umask(old);
  if (bound != 0 || chmod(path, 0600) != 0 || listen(fd, 8) != 0) {
    close(fd);
    return -1;
  }
  return fd;
}

static inline int nikol_accept(int listener) {
  int fd = accept(listener, NULL, NULL);
  if (fd < 0) return -1;
  int size = 1 << 20;
  fcntl(fd, F_SETFD, FD_CLOEXEC);
  nikol_no_sigpipe(fd);
  setsockopt(fd, SOL_SOCKET, SO_SNDBUF, &size, sizeof size);
  setsockopt(fd, SOL_SOCKET, SO_RCVBUF, &size, sizeof size);
  // Until the peer says Hello: reads wake every 250 ms, so that a peer that sends nothing cannot keep the one app slot.
  struct timeval wake = { 0, 250000 };
  setsockopt(fd, SOL_SOCKET, SO_RCVTIMEO, &wake, sizeof wake);
  return fd;
}

static inline int nikol_clear_read_timeout(int fd) {
  struct timeval none = { 0, 0 };
  return setsockopt(fd, SOL_SOCKET, SO_RCVTIMEO, &none, sizeof none);
}
