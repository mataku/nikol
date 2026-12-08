package io.github.mataku.nikol.lens.server

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

class LensRouterTest {
  private class Worker(val number: Int)

  private var made = 0
  private val router = LensRouter(limit = 3) { Worker(++made) }

  @Test
  fun eachLensGetsAWorkerOfItsOwn() {
    val a = router.open(1)!!
    val b = router.open(2)!!
    assertEquals(listOf(1, 2), listOf(a.number, b.number))
    assertSame(a, router.workerOf(1))
    assertSame(b, router.workerOf(2))
  }

  @Test
  fun aClosedLensLeavesItsWorkerToTheNext() {
    val first = router.open(1)!!
    assertSame(first, router.close(1))
    assertNull(router.workerOf(1))
    assertSame(first, router.open(2))
    assertEquals(1, router.workers)
  }

  @Test
  fun manyLensesOpenedAndClosedUseOneWorker() {
    repeat(1_000) { lens ->
      router.open(lens)
      router.close(lens)
    }
    assertEquals(1, router.workers)
  }

  @Test
  fun noMoreLensesThanTheLimit() {
    repeat(3) { assertEquals(it + 1, router.open(it)?.number) }
    assertNull(router.open(3))
    router.close(0)
    assertEquals(1, router.open(3)?.number)
  }

  @Test
  fun aNumberInUseIsRefused() {
    router.open(1)
    assertNull(router.open(1))
    assertEquals(1, router.workers)
  }

  @Test
  fun closingAnUnknownLensDoesNothing() {
    assertNull(router.close(9))
    assertEquals(0, router.workers)
  }
}
