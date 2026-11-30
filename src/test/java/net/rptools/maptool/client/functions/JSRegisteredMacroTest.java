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
package net.rptools.maptool.client.functions;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import java.math.BigDecimal;
import java.util.EmptyStackException;
import java.util.List;
import net.rptools.maptool.client.MapToolVariableResolver;
import net.rptools.maptool.client.script.javascript.JSScriptEngine;
import net.rptools.maptool.client.script.javascript.JSScriptEngine.ContextType;
import net.rptools.maptool.model.library.addon.AddOnTestLibrary;
import net.rptools.parser.ParserException;
import org.graalvm.polyglot.PolyglotException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** MacroScript functions that scripts register with {@code MTScript.registerMacro}. */
class JSRegisteredMacroTest {
  private AddOnTestLibrary.MapToolMocks mocks;
  private JSScriptEngine engine;

  @BeforeEach
  void setUp() {
    mocks = AddOnTestLibrary.mockMapTool(true);
    engine = JSScriptEngine.getInstance();
    engine.resetContexts();
  }

  @AfterEach
  void tearDown() {
    engine.resetContexts();
    mocks.close();
  }

  private JSScriptEngine.JSContext context(String name, boolean trusted) {
    return engine.ensureContext(name, ContextType.Regular, trusted);
  }

  private Object run(String macro, Object... args) throws ParserException {
    var function = engine.getMacro("js." + macro).orElseThrow();
    return function.childEvaluate(
        null, new MapToolVariableResolver(null), "js." + macro, List.of(args));
  }

  @Test
  void aTrustedScriptCanRegisterAMacro() {
    context("ns", true).eval("MTScript.registerMacro('hello', function (args) { return 'hi'; });");

    assertTrue(engine.getMacro("js.hello").isPresent());
  }

  @Test
  void anUntrustedScriptRegistersNothing() {
    context("ns", false).eval("MTScript.registerMacro('hello', function (args) { return 'hi'; });");

    assertTrue(engine.getMacro("js.hello").isEmpty());
  }

  @Test
  void reservedNamesAreRefused() {
    var ns = context("ns", true);

    for (var name : List.of("eval", "evalNS", "evalURI", "removeNS", "createNS")) {
      var e =
          assertThrows(
              PolyglotException.class,
              () -> ns.eval("MTScript.registerMacro('" + name + "', function (args) {});"));
      assertTrue(e.isHostException(), name);
      assertTrue(e.asHostException() instanceof ParserException, name);
    }
    assertTrue(engine.getMacro("js.eval").isEmpty());
  }

  @Test
  void reservedNamesAreRefusedEvenWhenUntrusted() {
    var ns = context("ns", false);

    assertThrows(
        PolyglotException.class,
        () -> ns.eval("MTScript.registerMacro('eval', function (args) {});"));
  }

  @Test
  void theMacroRunsInTheContextThatRegisteredIt() throws Exception {
    context("ns", true)
        .eval(
            "var calls = 0;MTScript.registerMacro('count', function (args) { calls += 1; return"
                + " calls; });");

    assertEquals(BigDecimal.valueOf(1), run("count"));
    assertEquals(BigDecimal.valueOf(2), run("count"));
    assertEquals(2, context("ns", true).eval("calls").asInt());
  }

  @Test
  void theMacroSeesTheStateOfItsOwnContextOnly() throws Exception {
    context("one", true)
        .eval("var who = 'one'; MTScript.registerMacro('who', function (args) { return who; });");
    context("two", true).eval("var who = 'two';");

    assertEquals("one", run("who"));
  }

  @Test
  void theMacroReceivesItsArgumentsAsAList() throws Exception {
    context("ns", true)
        .eval(
            "MTScript.registerMacro('add', function (args) { return args[0] + args[1]; });"
                + "MTScript.registerMacro('count', function (args) { return args.length; });");

    assertEquals(BigDecimal.valueOf(5), run("add", new BigDecimal("2"), new BigDecimal("3")));
    assertEquals("ab", run("add", "a", "b"));
    assertEquals(BigDecimal.valueOf(3), run("count", "x", "y", "z"));
    assertEquals(BigDecimal.valueOf(0), run("count"));
  }

  @Test
  void theContextStackIsRestoredAfterTheMacroRuns() throws Exception {
    context("ns", true)
        .eval(
            "MTScript.registerMacro('ok', function (args) { return 1; });"
                + "MTScript.registerMacro('bad', function (args) { throw new Error('x'); });");

    run("ok");
    assertFalse(engine.inTrustedContext());
    assertThrows(EmptyStackException.class, () -> engine.getCurrentContext());

    assertThrows(Exception.class, () -> run("bad"));
    assertFalse(engine.inTrustedContext());
    assertThrows(EmptyStackException.class, () -> engine.getCurrentContext());
  }

  @Test
  void theMacroRunsInATrustedContextWhenItsContextIsTrusted() throws Exception {
    context("ns", true)
        .eval(
            "MTScript.registerMacro('probe', function (args) {"
                + "  MTScript.registerMacro('registeredFromAMacro', function (a) { return 1; });"
                + "  return 'done'; });");

    run("probe");

    // Registering only works while the running script is trusted.
    assertTrue(engine.getMacro("js.registeredFromAMacro").isPresent());
  }

  @Test
  void undefinedAndNullResultsAreEmptyStrings() throws Exception {
    context("ns", true)
        .eval(
            "MTScript.registerMacro('nothing', function (args) {});"
                + "MTScript.registerMacro('nil', function (args) { return null; });");

    assertEquals("", run("nothing"));
    assertEquals("", run("nil"));
  }

  @Test
  void stringsAndNumbersAreReturnedAsTheyAre() throws Exception {
    context("ns", true)
        .eval(
            "MTScript.registerMacro('str', function (args) { return 'text'; });"
                + "MTScript.registerMacro('int', function (args) { return 42; });"
                + "MTScript.registerMacro('dbl', function (args) { return 2.5; });");

    assertEquals("text", run("str"));
    assertEquals(BigDecimal.valueOf(42), run("int"));
    assertEquals(BigDecimal.valueOf(2.5), run("dbl"));
  }

  @Test
  void arraysAreReturnedAsJson() throws Exception {
    context("ns", true)
        .eval("MTScript.registerMacro('list', function (args) { return [1, 'two', [3]]; });");

    var result = (String) run("list");

    assertEquals(JsonParser.parseString("[1, \"two\", [3]]"), JsonParser.parseString(result));
  }

  @Test
  void anErrorInTheMacroIsRaised() {
    context("ns", true)
        .eval("MTScript.registerMacro('bad', function (args) { throw new Error('nope'); });");

    assertThrows(RuntimeException.class, () -> run("bad"));
  }

  @Test
  void registeringAgainReplacesTheMacro() throws Exception {
    context("ns", true).eval("MTScript.registerMacro('m', function (args) { return 'first'; });");
    context("ns", true).eval("MTScript.registerMacro('m', function (args) { return 'second'; });");

    assertEquals("second", run("m"));
  }

  @Test
  void aMacroCanBeRegisteredByAnotherContext() throws Exception {
    context("a", true).eval("MTScript.registerMacro('m', function (args) { return 'a'; });");
    context("b", true).eval("MTScript.registerMacro('m', function (args) { return 'b'; });");

    assertEquals("b", run("m"));
  }

  @Test
  void resettingTheContextsForgetsTheMacros() {
    context("ns", true).eval("MTScript.registerMacro('m', function (args) { return 1; });");

    engine.resetContexts();

    assertTrue(engine.getMacro("js.m").isEmpty());
  }

  @Test
  void removingANamespaceKeepsItsMacros() {
    // The macro still holds its context, and keeps working. This is the behavior that is revisited
    // when contexts are closed and their macros removed.
    var ns = context("ns", true);
    ns.eval("MTScript.registerMacro('m', function (args) { return 1; });");

    ns.remove();

    assertTrue(engine.getMacro("js.m").isPresent());
  }
}
