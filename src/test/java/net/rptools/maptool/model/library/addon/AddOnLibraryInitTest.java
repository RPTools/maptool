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
package net.rptools.maptool.model.library.addon;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import net.rptools.maptool.client.script.javascript.JSScriptEngine;
import net.rptools.maptool.client.script.javascript.JSScriptEngine.ContextType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * What happens when an add-on library is initialized: its events run, and its JavaScript context is
 * set up.
 *
 * <p>These pin how initialization behaves before module support is added. In particular the events
 * run in a {@link ContextType#Regular} context although the add-on's own context is a {@link
 * ContextType#AddOn} one; the tests that say so are changed when the two are unified.
 */
class AddOnLibraryInitTest {
  private static final String COUNT_FIRST =
      "var firstRuns = (typeof firstRuns === 'undefined' ? 0 : firstRuns) + 1;";
  private static final String COUNT_INIT =
      "var initRuns = (typeof initRuns === 'undefined' ? 0 : initRuns) + 1;";

  private AddOnTestLibrary.MapToolMocks mocks;
  private final java.util.List<AddOnTestLibrary> libraries = new java.util.ArrayList<>();
  private JSScriptEngine engine;

  @BeforeEach
  void setUp() {
    mocks = AddOnTestLibrary.mockMapTool(true);
    engine = JSScriptEngine.getInstance();
    engine.resetContexts();
  }

  @AfterEach
  void tearDown() {
    libraries.forEach(AddOnTestLibrary::close);
    engine.resetContexts();
    mocks.close();
  }

  private AddOnTestLibrary.Builder builder(String base) {
    return AddOnTestLibrary.builder(AddOnTestLibrary.uniqueNamespace(base));
  }

  private AddOnLibrary build(AddOnTestLibrary.Builder builder) {
    var lib = builder.build();
    libraries.add(lib);
    return lib.library();
  }

  private static String contextName(AddOnLibrary library) {
    return "addon:" + library.getNamespace().join();
  }

  private int number(AddOnLibrary library, ContextType type, String variable) {
    var context = engine.getContext(contextName(library), type);
    if (context.isEmpty()) {
      return -1;
    }
    // The add-on's own thread may be running a script in the context right now, and a context
    // cannot be entered by two threads at once. Try again when that happens.
    for (int attempt = 0; ; attempt++) {
      try {
        var value = context.get().eval("typeof " + variable + " === 'undefined' ? 0 : " + variable);
        return value.asInt();
      } catch (IllegalStateException e) {
        if (attempt > 500) {
          throw e;
        }
        try {
          Thread.sleep(10);
        } catch (InterruptedException ie) {
          Thread.currentThread().interrupt();
          throw e;
        }
      }
    }
  }

  private void awaitNumber(AddOnLibrary library, String variable, int expected) {
    AddOnTestLibrary.await(
        variable + " to be " + expected,
        () -> number(library, ContextType.Regular, variable) == expected);
  }

  private boolean needsInit(AddOnLibrary library) throws Exception {
    return ((AddOnLibraryData) library.getLibraryData().get()).needsInitialization().get();
  }

  @Test
  void firstInitRunsOnlyTheFirstTimeAndInitRunsEveryTime() throws Exception {
    var library =
        build(
            builder("events")
                .file("events/first.js", COUNT_FIRST)
                .file("events/init.js", COUNT_INIT)
                .event("onFirstInit", "events/first.js", "")
                .event("onInit", "events/init.js", ""));

    library.initialize();
    awaitNumber(library, "initRuns", 1);
    assertEquals(1, number(library, ContextType.Regular, "firstRuns"));

    library.initialize();
    awaitNumber(library, "initRuns", 2);
    assertEquals(1, number(library, ContextType.Regular, "firstRuns"));
  }

  @Test
  void theAddOnIsMarkedInitializedAfterItsFirstInit() throws Exception {
    var library =
        build(
            builder("flag")
                .file("events/first.js", COUNT_FIRST)
                .event("onFirstInit", "events/first.js", ""));
    assertDoesNotThrow(library::initialize);

    AddOnTestLibrary.await(
        "the add-on to be initialized",
        () -> {
          try {
            return !needsInit(library);
          } catch (Exception e) {
            return false;
          }
        });
    assertEquals(1, number(library, ContextType.Regular, "firstRuns"));
  }

  @Test
  void aLeadingSlashInAnEventPathIsAccepted() {
    var library =
        build(
            builder("slash")
                .file("events/init.js", COUNT_INIT)
                .event("onInit", "/events/init.js", ""));

    library.initialize();

    awaitNumber(library, "initRuns", 1);
  }

  @Test
  void anAddOnWithNoEventsInitializesCleanly() {
    var library = build(builder("noevents").file("public/a.js", "1;"));

    assertDoesNotThrow(library::initialize);

    AddOnTestLibrary.await(
        "the add-on's context",
        () -> engine.getContext(contextName(library), ContextType.AddOn).isPresent());
    assertTrue(engine.getContext(contextName(library), ContextType.Regular).isEmpty());
  }

  @Test
  void mtScriptEventsAreRun() throws Exception {
    var library =
        build(
            builder("mts").event("onFirstInit", "", "firstMacro").event("onInit", "", "initMacro"));
    String ns = library.getNamespace().join();

    library.initialize();

    verify(mocks.parser(), timeout(5000).times(1))
        .runMacro(any(), eq("firstMacro@lib:" + ns), eq(""), eq(true));
    verify(mocks.parser(), timeout(5000).times(1))
        .runMacro(any(), eq("initMacro@lib:" + ns), eq(""), eq(true));
  }

  @Test
  void mtScriptFirstInitIsNotRunAgainOnTheSecondInitialization() throws Exception {
    var library =
        build(
            builder("mts2")
                .event("onFirstInit", "", "firstMacro")
                .event("onInit", "", "initMacro"));
    String ns = library.getNamespace().join();

    library.initialize();
    verify(mocks.parser(), timeout(5000).times(1))
        .runMacro(any(), eq("initMacro@lib:" + ns), eq(""), eq(true));
    library.initialize();

    verify(mocks.parser(), timeout(5000).times(2))
        .runMacro(any(), eq("initMacro@lib:" + ns), eq(""), eq(true));
    verify(mocks.parser(), times(1)).runMacro(any(), eq("firstMacro@lib:" + ns), eq(""), eq(true));
  }

  // Context handling

  @Test
  void eventsRunInARegularContextNotTheAddOnContext() {
    var library =
        build(
            builder("split")
                .file("events/init.js", COUNT_INIT)
                .event("onInit", "events/init.js", ""));

    library.initialize();

    awaitNumber(library, "initRuns", 1);
    // The add-on context is created, but the event does not run in it.
    assertTrue(engine.getContext(contextName(library), ContextType.AddOn).isPresent());
    assertEquals(0, number(library, ContextType.AddOn, "initRuns"));
  }

  @Test
  void theRegularContextOfAnAddOnIsTrusted() {
    var library =
        build(
            builder("trust")
                .file("events/init.js", COUNT_INIT)
                .event("onInit", "events/init.js", ""));

    library.initialize();

    awaitNumber(library, "initRuns", 1);
    assertTrue(
        engine.getContext(contextName(library), ContextType.Regular).orElseThrow().trusted());
    assertTrue(engine.getContext(contextName(library), ContextType.AddOn).orElseThrow().trusted());
  }

  @Test
  void initializingAgainReplacesTheAddOnContext() {
    var library = build(builder("replace").file("public/a.js", "1;"));
    library.initialize();
    AddOnTestLibrary.await(
        "the add-on's context",
        () -> engine.getContext(contextName(library), ContextType.AddOn).isPresent());
    var first = engine.getContext(contextName(library), ContextType.AddOn).orElseThrow();
    first.eval("var leftover = 1;");

    library.initialize();

    AddOnTestLibrary.await(
        "the add-on's context to be replaced",
        () -> engine.getContext(contextName(library), ContextType.AddOn).orElseThrow() != first);
    var second = engine.getContext(contextName(library), ContextType.AddOn).orElseThrow();
    assertEquals("undefined", second.eval("typeof leftover").asString());
  }

  @Test
  void initializingAgainKeepsTheStateOfTheRegularContext() {
    var library =
        build(
            builder("keep")
                .file("events/init.js", COUNT_INIT)
                .event("onInit", "events/init.js", ""));

    library.initialize();
    awaitNumber(library, "initRuns", 1);
    library.initialize();

    // The counter keeps counting, as the same context is reused; the unified AddOn context is
    // replaced instead, starting from nothing.
    awaitNumber(library, "initRuns", 2);
  }

  @Test
  void cleanupRemovesTheAddOnContext() {
    var library = build(builder("cleanup").file("public/a.js", "1;"));
    library.initialize();
    AddOnTestLibrary.await(
        "the add-on's context",
        () -> engine.getContext(contextName(library), ContextType.AddOn).isPresent());

    library.cleanup();

    assertTrue(engine.getContext(contextName(library), ContextType.AddOn).isEmpty());
  }

  @Test
  void cleanupLeavesTheRegularContextBehind() {
    var library =
        build(
            builder("leak")
                .file("events/init.js", COUNT_INIT)
                .event("onInit", "events/init.js", ""));
    library.initialize();
    awaitNumber(library, "initRuns", 1);

    library.cleanup();

    // The events ran in the Regular context, which cleanup does not know about.
    assertTrue(engine.getContext(contextName(library), ContextType.Regular).isPresent());
  }

  // Failures

  @Test
  void aMissingEventFileDoesNotMakeInitializeThrow() {
    var library = build(builder("missing").event("onInit", "events/nothing.js", ""));

    assertDoesNotThrow(library::initialize);
  }

  @Test
  void aMissingFirstInitFileLeavesTheAddOnUninitialized() throws Exception {
    var library =
        build(
            builder("missingfirst")
                .file("events/init.js", COUNT_INIT)
                .event("onFirstInit", "events/nothing.js", "")
                .event("onInit", "events/init.js", ""));

    library.initialize();
    AddOnTestLibrary.await(
        "the add-on's context",
        () -> engine.getContext(contextName(library), ContextType.AddOn).isPresent());
    Thread.sleep(500);

    // The failure stops the rest of initialization: onInit does not run, and the add-on is not
    // marked as initialized, so onFirstInit is tried again next time.
    assertTrue(needsInit(library));
    assertEquals(0, number(library, ContextType.Regular, "initRuns"));
    verify(mocks.parser(), never()).runMacro(any(), any(), any(), eq(true));
  }

  @Test
  void aScriptErrorInAnEventDoesNotMakeInitializeThrow() {
    var library =
        build(
            builder("throws")
                .file("events/init.js", "throw new Error('boom');")
                .event("onInit", "events/init.js", ""));

    assertDoesNotThrow(library::initialize);
  }
}
