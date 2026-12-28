plugins {
  id("nikol.multiplatform")
}

kotlin {
  jvm()
  macosArm64()
  // For commonTest on a Linux host, which cannot run macosArm64's tests.
  linuxX64()
}
