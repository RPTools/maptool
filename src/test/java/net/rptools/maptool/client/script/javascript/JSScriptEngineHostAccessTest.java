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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.rptools.maptool.client.script.javascript.JSScriptEngine.ContextType;
import net.rptools.maptool.client.script.javascript.api.MapToolJSAPIDefinition;
import org.graalvm.polyglot.HostAccess;
import org.graalvm.polyglot.PolyglotException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.reflections.Reflections;

/**
 * What scripts can reach on Java objects, and how values are converted when they cross between
 * JavaScript and Java.
 */
class JSScriptEngineHostAccessTest {

  /** A Java object a script can call, recording what it was passed. */
  public static class Probe {
    public Object last;

    @HostAccess.Export
    public void capture(Object value) {
      last = value;
    }

    @HostAccess.Export
    public Object echo(Object value) {
      return value;
    }

    @HostAccess.Export
    public BigInteger bigInteger() {
      return BigInteger.valueOf(5);
    }

    @HostAccess.Export
    public void fail() {
      throw new IllegalStateException("from Java");
    }

    public void notExported() {}
  }

  private JSScriptEngine engine;
  private JSScriptEngine.JSContext ns;
  private Probe probe;

  @BeforeEach
  void setUp() {
    engine = JSScriptEngine.getInstance();
    engine.resetContexts();
    ns = engine.ensureContext("ns", ContextType.Regular, true);
    probe = new Probe();
    ns.context().getBindings("js").putMember("probe", probe);
  }

  @AfterEach
  void tearDown() {
    engine.resetContexts();
  }

  // Export enforcement

  @Test
  void onlyExportedMethodsAreReachable() {
    assertEquals("function", ns.eval("typeof probe.capture").asString());
    assertEquals("undefined", ns.eval("typeof probe.notExported").asString());
    // Not even members inherited from Object.
    assertEquals("undefined", ns.eval("typeof probe.getClass").asString());
    assertEquals("undefined", ns.eval("typeof probe.hashCode").asString());
  }

  @Test
  void exportedMembersOfEveryApiClassAreReachableAndTheOthersAreNot() {
    Reflections reflections = new Reflections("net.rptools.maptool.client.script.javascript.api");
    var annotated = reflections.getTypesAnnotatedWith(MapToolJSAPIDefinition.class);
    assertFalse(annotated.isEmpty());

    for (var apiClass : annotated) {
      String variable =
          apiClass.getAnnotation(MapToolJSAPIDefinition.class).javaScriptVariableName();

      for (Method method : apiClass.getMethods()) {
        if (Modifier.isStatic(method.getModifiers())
            || method.getDeclaringClass() == Object.class) {
          continue;
        }
        boolean exported = method.isAnnotationPresent(HostAccess.Export.class);
        // An overloaded name is reachable if any overload is exported.
        boolean anyOverloadExported =
            java.util.Arrays.stream(apiClass.getMethods())
                .filter(m -> m.getName().equals(method.getName()))
                .anyMatch(m -> m.isAnnotationPresent(HostAccess.Export.class));
        String type = ns.eval("typeof " + variable + "." + method.getName()).asString();
        assertEquals(
            anyOverloadExported ? "function" : "undefined",
            type,
            variable + "." + method.getName() + (exported ? " (exported)" : " (not exported)"));
      }

      for (var field : apiClass.getFields()) {
        if (Modifier.isStatic(field.getModifiers())) {
          continue;
        }
        boolean exported = field.isAnnotationPresent(HostAccess.Export.class);
        String type = ns.eval("typeof " + variable + "." + field.getName()).asString();
        assertEquals(exported ? "object" : "undefined", type, variable + "." + field.getName());
      }
    }
  }

  @Test
  void javaExceptionsReachTheScriptAsHostExceptions() {
    var e = assertThrows(PolyglotException.class, () -> ns.eval("probe.fail()"));

    assertTrue(e.isHostException());
    assertInstanceOf(IllegalStateException.class, e.asHostException());
  }

  @Test
  void aScriptCanCatchAJavaException() {
    assertEquals("caught", ns.eval("try { probe.fail(); 'no' } catch (e) { 'caught' }").asString());
  }

  @Test
  void syntaxErrorsAreReportedAsSyntaxErrors() {
    var e = assertThrows(PolyglotException.class, () -> ns.eval("var = ;"));

    assertTrue(e.isSyntaxError());
    assertFalse(e.isHostException());
  }

  // JavaScript to Java

  @Test
  void arraysBecomeLists() {
    ns.eval("probe.capture([1, 2, 3])");

    var list = assertInstanceOf(List.class, probe.last);
    assertEquals(List.of(1, 2, 3), List.copyOf(list));
  }

  @Test
  void arraysWithExtraPropertiesStillBecomeLists() {
    ns.eval("var a = [1, 2]; a.extra = 'x'; probe.capture(a)");

    var list = assertInstanceOf(List.class, probe.last);
    assertEquals(2, list.size());
    assertEquals(1, list.get(0));
  }

  @Test
  void plainObjectsBecomeMaps() {
    ns.eval("probe.capture({ a: 1, b: 'two' })");

    var map = assertInstanceOf(Map.class, probe.last);
    assertEquals(1, map.get("a"));
    assertEquals("two", map.get("b"));
  }

  @Test
  void emptyObjectsBecomeMaps() {
    ns.eval("probe.capture({})");

    assertTrue(assertInstanceOf(Map.class, probe.last).isEmpty());
  }

  @Test
  void nestedStructuresAreConvertedAsTheyAreRead() {
    ns.eval("probe.capture({ list: [1, { deep: [true] }] })");

    var map = assertInstanceOf(Map.class, probe.last);
    var list = assertInstanceOf(List.class, map.get("list"));
    assertEquals(1, list.get(0));
    var inner = assertInstanceOf(Map.class, list.get(1));
    assertEquals(List.of(true), List.copyOf((List<?>) inner.get("deep")));
  }

  @Test
  void primitivesKeepTheirType() {
    ns.eval("probe.capture(1)");
    assertEquals(1, probe.last);
    ns.eval("probe.capture(1.5)");
    assertEquals(1.5, probe.last);
    ns.eval("probe.capture('text')");
    assertEquals("text", probe.last);
    ns.eval("probe.capture(true)");
    assertEquals(true, probe.last);
  }

  @Test
  void numbersTooLargeForAnIntBecomeDoubles() {
    ns.eval("probe.capture(2 ** 40)");

    assertEquals(Math.pow(2, 40), probe.last);
  }

  @Test
  void nullAndUndefinedBecomeNull() {
    ns.eval("probe.capture(null)");
    assertNull(probe.last);
    probe.last = "set";
    ns.eval("probe.capture(undefined)");
    assertNull(probe.last);
  }

  @Test
  void functionsCanBePassedToJava() {
    ns.eval("probe.capture(function (x) { return x + 1; })");

    assertInstanceOf(Map.class, probe.last);
  }

  // Java to JavaScript

  @Test
  void javaListsCanBeIterated() {
    ns.context().getBindings("js").putMember("list", new ArrayList<>(List.of(1, 2, 3)));

    assertEquals(
        6,
        ns.eval("var total = 0; for (var i = 0; i < list.length; i++) total += list[i]; total")
            .asInt());
  }

  @Test
  void javaListsCanBeWrittenTo() {
    var list = new ArrayList<>(List.of(1, 2));
    ns.context().getBindings("js").putMember("list", list);

    ns.eval("list[0] = 10");

    assertEquals(10, list.get(0));
  }

  @Test
  void javaMapsCanBeReadAndWrittenByKey() {
    var map = new HashMap<String, Object>(Map.of("k", "v"));
    ns.context().getBindings("js").putMember("map", map);

    assertEquals("v", ns.eval("map.k").asString());
    ns.eval("map.added = 1");
    assertEquals(1, map.get("added"));
  }

  @Test
  void valuesPassedThroughJavaComeBackUnchanged() {
    assertEquals("[1,2,3]", ns.eval("JSON.stringify(probe.echo([1, 2, 3]))").asString());
    assertEquals("s", ns.eval("probe.echo('s')").asString());
    assertTrue(ns.eval("probe.echo(null) === null").asBoolean());
  }

  /**
   * Behavior of GraalJS 21.2 that is documented to change in the 24.x upgrade. Each assertion pins
   * what 21.2 does today; when the upgrade changes one, review the change on purpose and update the
   * assertion rather than just making the test pass.
   */
  @Nested
  class ExpectedToChangeOnUpgrade {

    @Test
    void javaListsHaveNoArrayPrototypeMethods() {
      ns.context().getBindings("js").putMember("list", new ArrayList<>(List.of(1, 2)));

      assertEquals("undefined", ns.eval("typeof list.map").asString());
      assertEquals("undefined", ns.eval("typeof list.forEach").asString());
      assertFalse(ns.eval("list instanceof Array").asBoolean());
    }

    @Test
    void javaListsSerializeAsArrays() {
      ns.context().getBindings("js").putMember("list", new ArrayList<>(List.of(1, 2)));

      assertEquals("[1,2]", ns.eval("JSON.stringify(list)").asString());
    }

    @Test
    void javaMapEntriesAreNotEnumerable() {
      ns.context().getBindings("js").putMember("map", new HashMap<>(Map.of("k", "v")));

      assertEquals("", ns.eval("Object.keys(map).join()").asString());
      assertEquals("{}", ns.eval("JSON.stringify(map)").asString());
    }

    @Test
    void intlIsNotAvailable() {
      assertEquals("undefined", ns.eval("typeof Intl").asString());
    }

    @Test
    void javaBigIntegersAreOpaqueHostObjects() {
      assertEquals("object", ns.eval("typeof probe.bigInteger()").asString());
      assertEquals("5", ns.eval("String(probe.bigInteger())").asString());
    }

    @Test
    void bigIntsPassedToJavaBecomeTheSmallestFittingType() {
      ns.eval("probe.capture(10n)");

      assertEquals((byte) 10, probe.last);
    }

    @Test
    void ecmaScript2022FeaturesAreNotAvailable() {
      assertEquals("undefined", ns.eval("typeof [].at").asString());
      assertEquals("undefined", ns.eval("typeof Object.hasOwn").asString());
    }
  }
}
