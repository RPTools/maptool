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

import java.awt.EventQueue;
import java.lang.reflect.InvocationTargetException;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * The single thread that owns the campaign model.
 *
 * <h2>Why this exists</h2>
 *
 * <p>The campaign model is not thread safe. It stays correct by confinement: every read and write
 * happens on one thread, so no two threads are ever in the model at once. Work that arrives on
 * other threads, such as messages handled on socket threads, is handed to that thread instead of
 * touching the model itself.
 *
 * <p>In the client that thread is the AWT event dispatch thread (EDT), and the confinement is
 * load-bearing in both directions: changing the model posts to {@code MapToolEventBus}, which
 * delivers synchronously to subscribers that include Swing components. This class names the role
 * instead of assuming the EDT fills it.
 *
 * <ul>
 *   <li>By default the model thread is the EDT, and this class delegates to {@link EventQueue}. The
 *       client keeps exactly the thread it has always used.
 *   <li>A process with no user interface, such as a dedicated server, calls {@link
 *       #useDedicatedThread()} once at startup. The model thread is then a single thread named
 *       {@value #THREAD_NAME}, owned by this class.
 * </ul>
 *
 * <p>Which path is used is chosen by the program, never by whether a display is available, so a
 * server started on a desktop machine still gets its own thread, and tests can exercise either path
 * deliberately.
 *
 * <h2>Finding code that misses it</h2>
 *
 * <p>Confinement only holds for code that goes through this class. {@link #checkModelThread()}
 * makes a missed path visible: called where the model is changed, it does nothing on the model
 * thread, and otherwise reports the caller. With the system property {@value #STRICT_PROPERTY} set
 * to {@code true}, as in tests and development runs, it throws. Without it, it logs a warning with
 * a stack trace, once per call site, so a release build reports a missed path without failing a
 * game.
 *
 * <h2>If you are editing this class</h2>
 *
 * <ul>
 *   <li>There must only ever be one model thread. Do not grow the executor beyond a single thread,
 *       and do not add a second queue.
 *   <li>Keep the two paths equivalent. Anything added here has to behave the same on the EDT and on
 *       the dedicated thread, or the client and a server will quietly diverge.
 *   <li>A task from {@link #invokeLater} that throws is logged, and the tasks after it still run,
 *       as on the EDT.
 *   <li>{@link #invokeAndWait} runs the task inline when the caller is already on the model thread,
 *       on both paths. {@link EventQueue#invokeAndWait} throws when called from the EDT, so code
 *       that worked on the dedicated thread would otherwise fail in the client. Waiting on the
 *       model thread from a task that the model thread is itself waiting for can still deadlock, as
 *       it can with {@link EventQueue#invokeAndWait}.
 * </ul>
 */
public final class ModelThread {
  private static final Logger log = LogManager.getLogger(ModelThread.class);

  /** The name of the dedicated model thread. */
  public static final String THREAD_NAME = "maptool-model";

  /** The system property that makes {@link #checkModelThread()} throw instead of logging. */
  public static final String STRICT_PROPERTY = "maptool.modelThread.strict";

  /** The dedicated thread's executor, or {@code null} while the model thread is the EDT. */
  private static volatile ExecutorService executor;

  /** The dedicated thread, once its executor has started it. */
  private static volatile Thread thread;

  /** The call sites {@link #checkModelThread()} has already reported. */
  private static final Set<String> reportedCallSites = ConcurrentHashMap.newKeySet();

  private ModelThread() {}

  /**
   * Makes the model thread a dedicated thread instead of the EDT. Call it once, at startup, before
   * any model work, in a process that has no user interface.
   *
   * @throws IllegalStateException if the dedicated thread is already in use
   */
  public static synchronized void useDedicatedThread() {
    if (executor != null) {
      throw new IllegalStateException("The dedicated model thread is already in use");
    }
    executor =
        Executors.newSingleThreadExecutor(
            runnable -> {
              Thread t = new Thread(runnable, THREAD_NAME);
              t.setDaemon(true);
              thread = t;
              return t;
            });
  }

  /**
   * Makes the model thread the EDT again, after the tasks already queued on the dedicated thread
   * have run. Only for tests, which exercise both paths in one process.
   */
  static synchronized void useEventDispatchThread() throws InterruptedException {
    if (executor == null) {
      return;
    }
    executor.shutdown();
    if (!executor.awaitTermination(10, TimeUnit.SECONDS)) {
      throw new IllegalStateException("The dedicated model thread did not finish its tasks");
    }
    executor = null;
    thread = null;
  }

  /**
   * @return {@code true} if the dedicated thread is the model thread, {@code false} if the EDT is
   */
  public static boolean usesDedicatedThread() {
    return executor != null;
  }

  /**
   * @return {@code true} if the caller is running on the model thread
   */
  public static boolean isModelThread() {
    if (executor == null) {
      return EventQueue.isDispatchThread();
    }
    return Thread.currentThread() == thread;
  }

  /**
   * Runs a task on the model thread later. Tasks run in the order they were submitted.
   *
   * @param task the task to run
   */
  public static void invokeLater(Runnable task) {
    ExecutorService dedicated = executor;
    if (dedicated == null) {
      EventQueue.invokeLater(task);
    } else {
      dedicated.execute(() -> runLogged(task));
    }
  }

  /**
   * Runs a task on the model thread and waits for its result. If the caller is already on the model
   * thread, the task runs inline.
   *
   * @param task the task to run
   * @param <T> the type of the task's result
   * @return the task's result
   * @throws ExecutionException if the task throws; the cause is what it threw
   * @throws InterruptedException if the caller is interrupted while waiting
   */
  public static <T> T invokeAndWait(Callable<T> task)
      throws ExecutionException, InterruptedException {
    FutureTask<T> future = new FutureTask<>(task);
    if (isModelThread()) {
      future.run();
      return future.get();
    }
    ExecutorService dedicated = executor;
    if (dedicated == null) {
      try {
        EventQueue.invokeAndWait(future);
      } catch (InvocationTargetException e) {
        throw new ExecutionException(e.getCause());
      }
    } else {
      dedicated.execute(future);
    }
    return future.get();
  }

  /**
   * Reports the caller if it is not on the model thread: throws when {@value #STRICT_PROPERTY} is
   * {@code true}, and otherwise logs a warning with a stack trace the first time a call site is
   * reported. Does nothing on the model thread.
   *
   * @throws IllegalStateException if the caller is not on the model thread and {@value
   *     #STRICT_PROPERTY} is {@code true}
   */
  public static void checkModelThread() {
    if (isModelThread()) {
      return;
    }
    var problem =
        new IllegalStateException(
            "The campaign model was used on thread \""
                + Thread.currentThread().getName()
                + "\" instead of the model thread");
    if (Boolean.getBoolean(STRICT_PROPERTY)) {
      throw problem;
    }
    StackTraceElement[] stack = problem.getStackTrace();
    String callSite = stack.length > 1 ? stack[1].toString() : "unknown";
    if (reportedCallSites.add(callSite)) {
      log.warn("{} (reported once for {})", problem.getMessage(), callSite, problem);
    }
  }

  /**
   * @return how many call sites {@link #checkModelThread()} has reported; for tests
   */
  static int reportedCallSiteCount() {
    return reportedCallSites.size();
  }

  private static void runLogged(Runnable task) {
    try {
      task.run();
    } catch (Throwable t) {
      log.error("Uncaught exception on the model thread", t);
    }
  }
}
