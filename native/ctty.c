#include <stdio.h>
#include <sys/ioctl.h>
#include <unistd.h>

int main(int argc, char **argv) {
  (void)argc;
  if (ioctl(0, TIOCSCTTY, 0) != 0) perror("TIOCSCTTY");
  execvp(argv[1], argv + 1);
  perror("exec");
  return 127;
}
