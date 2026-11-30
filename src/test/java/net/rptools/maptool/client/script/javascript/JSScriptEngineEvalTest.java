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
package net.rptools.maptool.client.script.javascript;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.EmptyStackException;
import java.util.List;
import java.util.Map;
import net.rptools.maptool.client.script.javascript.JSScriptEngine.ContextType;
import net.rptools.maptool.client.script.javascript.api.MapToolJSAPIDefinition;
import org.graalvm.polyglot.PolyglotException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.reflections.Reflections;

/** Evaluating scripts in {@link JSScriptEngine} contexts. */
class JSScriptEngineEvalTest {

  private JSScriptEngine engine;

  @BeforeEach
  void setUp() {
    engine = JSScriptEngine.getInstance();
    engine.resetContexts();
  }

  @AfterEach
  void tearDown() {
    engine.resetContexts();
  }

  private JSScriptEngine.JSContext regular(String name) {
    return engine.ensureContext(name, ContextType.Regular, true);
  }

  // State

  @Test
  void stateIsKeptBetweenEvalsInTheSameNamespace() {
    var ns = regular("ns");
    ns.eval("var counter = 1;");
    ns.eval("counter += 41;");

    assertEquals(42, ns.eval("counter").asInt());
  }

  @Test
  void namespacesDoNotShareState() {
    regular("one").eval("var secret = 'one';");

    assertEquals("undefined", regular("two").eval("typeof secret").asString());
  }

  @Test
  void anonymousScriptsDoNotKeepState() {
    var first = engine.ensureContext("<anonymous>", ContextType.Anonymous, true);
    first.eval("globalThis.leak = 1;");
    var second = engine.ensureContext("<anonymous>", ContextType.Anonymous, true);

    assertEquals("undefined", second.eval("return typeof leak;").asString());
  }

  // Anonymous wrapping

  @Test
  void anonymousScriptsAreWrappedInAFunctionSoTheyCanReturn() {
    var anon = engine.ensureContext("<anonymous>", ContextType.Anonymous, true);

    assertEquals(7, anon.eval("return 3 + 4;").asInt());
  }

  @Test
  void anonymousScriptsSeeTheirCallingArgumentsAsArgs() {
    var anon = engine.ensureContext("<anonymous>", ContextType.Anonymous, true);

    // Nothing has pushed calling arguments, so there are none.
    assertEquals(0, anon.eval("return args.length;").asInt());
  }

  @Test
  void regularScriptsAreNotWrapped() {
    assertThrows(PolyglotException.class, () -> regular("ns").eval("return 1;"));
  }

  // Context stack

  @Test
  void theContextStackIsRestoredWhenAScriptThrows() {
    var ns = regular("ns");

    assertThrows(PolyglotException.class, () -> ns.eval("throw new Error('boom');"));

    assertFalse(engine.inTrustedContext());
    assertThrows(EmptyStackException.class, () -> engine.getCurrentContext());
  }

  @Test
  void theContextStackIsRestoredWhenAScriptHasASyntaxError() {
    var ns = regular("ns");

    var e = assertThrows(PolyglotException.class, () -> ns.eval("var = ;"));

    assertTrue(e.isSyntaxError());
    assertThrows(EmptyStackException.class, () -> engine.getCurrentContext());
  }

  // Language level

  @Test
  void ecmaScript2021FeaturesAreAvailable() {
    var ns = regular("ns");

    assertEquals("a-b-c", ns.eval("'a.b.c'.replaceAll('.', '-')").asString());
    assertEquals(1000000, ns.eval("1_000_000").asInt());
    assertEquals("x", ns.eval("var v = null; v ??= 'x'; v").asString());
    assertEquals(
        "ok",
        ns.eval("let r; Promise.any([Promise.resolve('ok')]).then(x => r = x); 'ok'").asString());
    assertEquals(3, ns.eval("[1, 2, 3]?.length").asInt());
    assertEquals("1n", ns.eval("String(1n) + 'n'").asString());
  }

  @Test
  void importAndExportAreSyntaxErrorsInClassicScripts() {
    var ns = regular("ns");

    var importError =
        assertThrows(PolyglotException.class, () -> ns.eval("import { a } from './a.mjs';"));
    assertTrue(importError.isSyntaxError());
    var exportError = assertThrows(PolyglotException.class, () -> ns.eval("export const a = 1;"));
    assertTrue(exportError.isSyntaxError());
  }

  // API bindings

  @Test
  void everyApiDefinitionIsBoundInEveryContext() {
    Reflections reflections = new Reflections("net.rptools.maptool.client.script.javascript.api");
    var annotated = reflections.getTypesAnnotatedWith(MapToolJSAPIDefinition.class);
    assertFalse(annotated.isEmpty());

    for (ContextType type : ContextType.values()) {
      var context = engine.ensureContext("bindings-" + type, type, true);
      for (var apiClass : annotated) {
        String variable =
            apiClass.getAnnotation(MapToolJSAPIDefinition.class).javaScriptVariableName();
        String script = type == ContextType.Anonymous ? "return typeof " : "typeof ";
        assertEquals(
            "object",
            context.eval(script + variable + (type == ContextType.Anonymous ? ";" : "")).asString(),
            variable + " in " + type);
      }
    }
  }

  @Test
  void theExpectedApisExist() {
    var ns = regular("ns");

    assertEquals("object", ns.eval("typeof MapTool").asString());
    assertEquals("object", ns.eval("typeof MTScript").asString());
    assertEquals("function", ns.eval("typeof MTScript.registerMacro").asString());
    assertEquals("object", ns.eval("typeof MapTool.chat").asString());
    assertEquals("object", ns.eval("typeof MapTool.tokens").asString());
    assertEquals("object", ns.eval("typeof MapTool.clientInfo").asString());
  }

  // Sandbox

  @Test
  void scriptsCannotLookUpJavaClasses() {
    var ns = regular("ns");

    assertThrows(PolyglotException.class, () -> ns.eval("Java.type('java.io.File')"));
    assertThrows(
        PolyglotException.class,
        () -> ns.eval("Java.type('java.lang.System').getProperty('user.home')"));
  }

  @Test
  void scriptsCannotReadHostFiles() {
    var ns = regular("ns");

    assertThrows(PolyglotException.class, () -> ns.eval("load('/etc/hosts')"));
    assertThrows(PolyglotException.class, () -> ns.eval("readFile('/etc/hosts')"));
  }

  @Test
  void anonymousScriptsAreSandboxedToo() {
    var anon = engine.ensureContext("<anonymous>", ContextType.Anonymous, true);

    assertThrows(PolyglotException.class, () -> anon.eval("return load('/etc/hosts');"));
    assertThrows(PolyglotException.class, () -> anon.eval("return Java.type('java.io.File');"));
  }

  @Test
  void addOnContextsAreSandboxedToo() {
    var addOn = engine.ensureContext("addon:test", ContextType.AddOn, true);

    assertThrows(PolyglotException.class, () -> addOn.eval("load('/etc/hosts')"));
    assertThrows(PolyglotException.class, () -> addOn.eval("Java.type('java.io.File')"));
  }

  // Host collections

  @Test
  void javaListsCanBeIndexed() {
    var ns = regular("ns");
    ns.context().getBindings("js").putMember("list", List.of("a", "b", "c"));

    assertEquals("b", ns.eval("list[1]").asString());
    assertEquals(3, ns.eval("list.length").asInt());
  }

  @Test
  void javaMapsCanBeReadByKey() {
    var ns = regular("ns");
    ns.context().getBindings("js").putMember("map", Map.of("k", "v"));

    assertEquals("v", ns.eval("map.k").asString());
    // Only exported methods are reachable, so Map's own methods are not.
    assertThrows(PolyglotException.class, () -> ns.eval("map.get('k')"));
  }
}
