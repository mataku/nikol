#include <stdio.h>
#include <sys/ioctl.h>
#include <unistd.h>

int main(int argc, char **argv) {
  // Without a program to run, argv[1] is the NULL that ends argv, which execvp must not be given.
  if (argc < 2) return 127;
  if (ioctl(0, TIOCSCTTY, 0) != 0) perror("TIOCSCTTY");
  execvp(argv[1], argv + 1);
  perror("exec");
  return 127;
}
