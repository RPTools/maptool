/*
 * This software Copyright by the RPTools.net development team, and
 * licensed under the Affero GPL Version 3 or, at your option, any later
 * version.
 *
 * MapTool Source Code is distributed in the hope that it will be
 * useful, but WITHOUT ANY WARRANTY; without even the implied warranty
 * of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 *
 * You should have received a copy of the GNU Affero General Public
 * License * along with this source Code.  If not, please visit
 * <https://www.gnu.org/licenses/> and specifically the Affero license
 * text at <https://www.gnu.org/licenses/agpl.html>.
 */
package net.rptools.maptool.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.EventQueue;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Each behaviour is checked on both paths: the EDT, and the dedicated thread. A test that deadlocks
 * on the model thread fails after the timeout instead of hanging the build.
 */
@Timeout(30)
public class ModelThreadTest {

  enum Path {
    EVENT_DISPATCH_THREAD,
    DEDICATED_THREAD
  }

  private static void use(Path path) throws InterruptedException {
    ModelThread.useEventDispatchThread();
    if (path == Path.DEDICATED_THREAD) {
      ModelThread.useDedicatedThread();
    }
  }

  @AfterEach
  void backToTheEventDispatchThread() throws InterruptedException {
    ModelThread.useEventDispatchThread();
  }

  @ParameterizedTest
  @EnumSource(Path.class)
  void tasksRunInSubmissionOrder(Path path) throws InterruptedException {
    use(path);
    final int taskCount = 200;
    List<Integer> executed = new CopyOnWriteArrayList<>();
    CountDownLatch done = new CountDownLatch(taskCount);

    for (int i = 0; i < taskCount; i++) {
      final int index = i;
      ModelThread.invokeLater(
          () -> {
            executed.add(index);
            done.countDown();
          });
    }

    assertTrue(done.await(10, TimeUnit.SECONDS), "tasks did not complete");
    for (int i = 0; i < taskCount; i++) {
      assertEquals(i, executed.get(i), "task " + i + " ran out of order");
    }
  }

  @ParameterizedTest
  @EnumSource(Path.class)
  void allTasksRunOnOneThreadThatIsTheModelThread(Path path) throws InterruptedException {
    use(path);
    final int taskCount = 50;
    List<Thread> threads = new CopyOnWriteArrayList<>();
    List<Boolean> onModelThread = new CopyOnWriteArrayList<>();
    CountDownLatch done = new CountDownLatch(taskCount);

    for (int i = 0; i < taskCount; i++) {
      ModelThread.invokeLater(
          () -> {
            threads.add(Thread.currentThread());
            onModelThread.add(ModelThread.isModelThread());
            done.countDown();
          });
    }

    assertTrue(done.await(10, TimeUnit.SECONDS), "tasks did not complete");
    assertFalse(ModelThread.isModelThread(), "the test thread must not be the model thread");
    for (int i = 0; i < taskCount; i++) {
      assertSame(threads.get(0), threads.get(i), "task " + i + " ran on a different thread");
      assertTrue(onModelThread.get(i), "task " + i + " did not see itself on the model thread");
    }
  }

  @Test
  void theDefaultModelThreadIsTheEventDispatchThread() throws Exception {
    assertFalse(ModelThread.usesDedicatedThread());
    assertTrue(ModelThread.invokeAndWait(EventQueue::isDispatchThread));
  }

  @Test
  void theDedicatedThreadIsNamedAndIsNotTheEventDispatchThread() throws Exception {
    use(Path.DEDICATED_THREAD);
    assertTrue(ModelThread.usesDedicatedThread());
    assertEquals(
        ModelThread.THREAD_NAME, ModelThread.invokeAndWait(() -> Thread.currentThread().getName()));
    assertFalse(ModelThread.invokeAndWait(EventQueue::isDispatchThread));

    AtomicReference<Boolean> onModelThread = new AtomicReference<>();
    EventQueue.invokeAndWait(() -> onModelThread.set(ModelThread.isModelThread()));
    assertFalse(onModelThread.get(), "the EDT must not count as the model thread");
  }

  @Test
  void theDedicatedThreadCanOnlyBeInstalledOnce() throws InterruptedException {
    use(Path.DEDICATED_THREAD);
    assertThrows(IllegalStateException.class, ModelThread::useDedicatedThread);
  }

  @ParameterizedTest
  @EnumSource(Path.class)
  void aFailingTaskDoesNotStopTheQueue(Path path) throws InterruptedException {
    use(path);
    CountDownLatch done = new CountDownLatch(1);
    ModelThread.invokeLater(
        () -> {
          throw new IllegalStateException("expected by the test");
        });
    ModelThread.invokeLater(done::countDown);
    assertTrue(done.await(10, TimeUnit.SECONDS), "the queue stopped after a failing task");
  }

  @ParameterizedTest
  @EnumSource(Path.class)
  void invokeAndWaitReturnsTheResultAndPassesOnAFailure(Path path) throws Exception {
    use(path);
    assertEquals(42, ModelThread.invokeAndWait(() -> 42));
    assertTrue(ModelThread.invokeAndWait(ModelThread::isModelThread));

    ExecutionException e =
        assertThrows(
            ExecutionException.class,
            () ->
                ModelThread.invokeAndWait(
                    () -> {
                      throw new IllegalStateException("expected by the test");
                    }));
    assertInstanceOf(IllegalStateException.class, e.getCause());
  }

  /** On the EDT path this is the case where {@link EventQueue#invokeAndWait} would throw. */
  @ParameterizedTest
  @EnumSource(Path.class)
  void invokeAndWaitOnTheModelThreadRunsInline(Path path) throws Exception {
    use(path);
    Thread outer = ModelThread.invokeAndWait(Thread::currentThread);
    Thread inner =
        ModelThread.invokeAndWait(() -> ModelThread.invokeAndWait(Thread::currentThread));
    assertSame(outer, inner);

    AtomicReference<Object> fromInvokeLater = new AtomicReference<>();
    CountDownLatch done = new CountDownLatch(1);
    ModelThread.invokeLater(
        () -> {
          try {
            fromInvokeLater.set(ModelThread.invokeAndWait(() -> 7));
          } catch (Exception e) {
            fromInvokeLater.set(e);
          }
          done.countDown();
        });
    assertTrue(done.await(10, TimeUnit.SECONDS), "the task did not complete");
    assertEquals(7, fromInvokeLater.get());
  }

  @ParameterizedTest
  @EnumSource(Path.class)
  void checkModelThreadPassesOnTheModelThread(Path path) throws Exception {
    use(path);
    withStrict("true", () -> ModelThread.invokeAndWait(this::check));
  }

  @ParameterizedTest
  @EnumSource(Path.class)
  void checkModelThreadThrowsOffTheModelThreadWhenStrict(Path path) throws Exception {
    use(path);
    withStrict(
        "true",
        () -> {
          var e = assertThrows(IllegalStateException.class, ModelThread::checkModelThread);
          assertTrue(e.getMessage().contains(Thread.currentThread().getName()), e.getMessage());
          return null;
        });
  }

  /** Which call sites have been reported is the same on both paths, so one path is enough. */
  @Test
  void checkModelThreadReportsEachCallSiteOnceWhenNotStrict() throws Exception {
    withStrict(
        null,
        () -> {
          int before = ModelThread.reportedCallSiteCount();
          for (int i = 0; i < 3; i++) {
            ModelThread.checkModelThread();
          }
          int afterFirstSite = ModelThread.reportedCallSiteCount();
          check();
          int afterSecondSite = ModelThread.reportedCallSiteCount();

          assertEquals(
              before + 1, afterFirstSite, "the first call site was not reported exactly once");
          assertEquals(
              afterFirstSite + 1, afterSecondSite, "the second call site was not reported");
          return null;
        });
  }

  private Object check() {
    ModelThread.checkModelThread();
    return null;
  }

  private static void withStrict(String value, Callable<?> body) throws Exception {
    String previous = System.getProperty(ModelThread.STRICT_PROPERTY);
    try {
      if (value == null) {
        System.clearProperty(ModelThread.STRICT_PROPERTY);
      } else {
        System.setProperty(ModelThread.STRICT_PROPERTY, value);
      }
      body.call();
    } finally {
      if (previous == null) {
        System.clearProperty(ModelThread.STRICT_PROPERTY);
      } else {
        System.setProperty(ModelThread.STRICT_PROPERTY, previous);
      }
    }
  }
}
