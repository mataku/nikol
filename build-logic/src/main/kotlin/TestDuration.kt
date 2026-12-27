import org.gradle.api.logging.Logger
import org.gradle.api.tasks.testing.TestDescriptor
import org.gradle.api.tasks.testing.TestListener
import org.gradle.api.tasks.testing.TestResult

/** Logs how long a test task's tests ran, once they all have. */
// The log's times do not tell: Gradle prints what a running task wrote, under the task's name, before the task has ended.
class TestDuration(private val task: String, private val logger: Logger) : TestListener {
  override fun beforeSuite(suite: TestDescriptor) = Unit

  override fun afterSuite(suite: TestDescriptor, result: TestResult) {
    if (suite.parent != null) return
    logger.lifecycle("$task ran ${result.testCount} tests in ${"%.1f".format((result.endTime - result.startTime) / 1000.0)} s")
  }

  override fun beforeTest(test: TestDescriptor) = Unit

  override fun afterTest(test: TestDescriptor, result: TestResult) = Unit
}
