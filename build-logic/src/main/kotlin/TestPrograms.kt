import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.testing.Test

/**
 * Builds the program [module] makes, in debug and for the system this build runs on, before the tests, and names its path in the system property [property].
 * With [onLinux] false, the module is not built for Linux: there the property stays unset, and the tests that start the program skip themselves with macOnly.
 */
fun Test.usesProgram(module: String, baseName: String, property: String, onLinux: Boolean) {
  val mac = System.getProperty("os.name").startsWith("Mac")
  if (!mac && !onLinux) return
  val target = if (mac) "macosArm64" else "linuxX64"
  dependsOn("$module:linkDebugExecutable${target.replaceFirstChar(Char::uppercase)}")
  val program = project.project(module).layout.buildDirectory.file("bin/$target/debugExecutable/$baseName.kexe")
  systemProperty(property, program.get().asFile.absolutePath)
  // The path alone reaches the inputs through the system property; without the file, a cached result would stand for a program that has since changed.
  inputs.file(program).withPropertyName(property).withPathSensitivity(PathSensitivity.NONE)
}
