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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.EmptyStackException;
import net.rptools.maptool.client.script.javascript.JSScriptEngine.ContextType;
import org.graalvm.polyglot.HostAccess;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** How {@link JSScriptEngine} creates, finds, replaces and removes its contexts. */
class JSScriptEngineContextTest {

  /** Lets a script ask the engine whether it is running in a trusted context. */
  public static class TrustProbe {
    @HostAccess.Export
    public boolean trusted() {
      return JSScriptEngine.getInstance().inTrustedContext();
    }
  }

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

  @Test
  void ensureContextReturnsTheSameContextForTheSameNameAndType() {
    var first = engine.ensureContext("ns", ContextType.Regular, false);
    var second = engine.ensureContext("ns", ContextType.Regular, true);

    assertSame(first, second);
    // The trust flag only applies when the context is created.
    assertFalse(second.trusted());
    assertEquals("ns", second.name());
  }

  @Test
  void ensureContextCreatesDifferentContextsForDifferentNames() {
    var a = engine.ensureContext("a", ContextType.Regular, false);
    var b = engine.ensureContext("b", ContextType.Regular, false);

    assertNotSame(a, b);
  }

  @Test
  void regularAndAddOnContextsWithTheSameNameAreIndependent() {
    var regular = engine.ensureContext("same", ContextType.Regular, true);
    var addOn = engine.ensureContext("same", ContextType.AddOn, true);

    assertNotSame(regular, addOn);
    regular.eval("var shared = 'regular';");
    addOn.eval("var shared = 'addon';");

    assertEquals("regular", regular.eval("shared").asString());
    assertEquals("addon", addOn.eval("shared").asString());
    assertSame(regular, engine.getContext("same", ContextType.Regular).orElseThrow());
    assertSame(addOn, engine.getContext("same", ContextType.AddOn).orElseThrow());
  }

  @Test
  void anonymousContextsAreAlwaysNewAndNeverStored() {
    var first = engine.ensureContext("<anonymous>", ContextType.Anonymous, false);
    var second = engine.ensureContext("<anonymous>", ContextType.Anonymous, false);

    assertNotSame(first, second);
    assertTrue(engine.getContext("<anonymous>", ContextType.Anonymous).isEmpty());
    assertTrue(engine.getContexts(ContextType.Anonymous).isEmpty());
    assertNotNull(engine.createContextIfAbsent("<anonymous>", ContextType.Anonymous, false));
  }

  @Test
  void createContextIfAbsentReturnsNullWhenOneExists() {
    var created = engine.createContextIfAbsent("ns", ContextType.Regular, false);

    assertNotNull(created);
    assertNull(engine.createContextIfAbsent("ns", ContextType.Regular, true));
    assertSame(created, engine.getContext("ns", ContextType.Regular).orElseThrow());
    // The same name is free in another type.
    assertNotNull(engine.createContextIfAbsent("ns", ContextType.AddOn, true));
  }

  @Test
  void putContextReplacesAnExistingContext() {
    var old = engine.ensureContext("ns", ContextType.Regular, false);
    old.eval("var x = 1;");

    var replacement = engine.putContext("ns", ContextType.Regular, true);

    assertNotSame(old, replacement);
    assertTrue(replacement.trusted());
    assertSame(replacement, engine.getContext("ns", ContextType.Regular).orElseThrow());
    assertEquals("undefined", replacement.eval("typeof x").asString());
  }

  @Test
  void putContextOfAnonymousTypeIsNotStored() {
    var context = engine.putContext("anon", ContextType.Anonymous, false);

    assertNotNull(context);
    assertTrue(engine.getContext("anon", ContextType.Anonymous).isEmpty());
  }

  @Test
  void getContextIsEmptyForUnknownNames() {
    assertTrue(engine.getContext("missing", ContextType.Regular).isEmpty());
    assertTrue(engine.getContext("missing", ContextType.AddOn).isEmpty());
  }

  @Test
  void getContextsListsOnlyContextsOfTheRequestedType() {
    var r1 = engine.ensureContext("r1", ContextType.Regular, false);
    var r2 = engine.ensureContext("r2", ContextType.Regular, false);
    var a1 = engine.ensureContext("a1", ContextType.AddOn, true);

    assertEquals(2, engine.getContexts(ContextType.Regular).size());
    assertTrue(engine.getContexts(ContextType.Regular).containsAll(java.util.List.of(r1, r2)));
    assertEquals(
        java.util.List.of(a1), java.util.List.copyOf(engine.getContexts(ContextType.AddOn)));
  }

  @Test
  void removeTakesTheContextOutOfTheEngine() {
    var context = engine.ensureContext("ns", ContextType.Regular, false);

    context.remove();

    assertTrue(engine.getContext("ns", ContextType.Regular).isEmpty());
  }

  @Test
  void removingAReplacedContextLeavesItsReplacementInPlace() {
    var old = engine.ensureContext("ns", ContextType.Regular, false);
    var replacement = engine.putContext("ns", ContextType.Regular, false);

    old.remove();

    assertSame(replacement, engine.getContext("ns", ContextType.Regular).orElseThrow());
  }

  @Test
  void removingAnAnonymousContextIsHarmless() {
    var context = engine.ensureContext("<anonymous>", ContextType.Anonymous, false);

    context.remove();
  }

  @Test
  void resetContextsRemovesEverything() {
    engine.ensureContext("r", ContextType.Regular, false);
    engine.ensureContext("a", ContextType.AddOn, true);

    engine.resetContexts();

    assertTrue(engine.getContexts(ContextType.Regular).isEmpty());
    assertTrue(engine.getContexts(ContextType.AddOn).isEmpty());
  }

  @Test
  void trustFlagIsRecordedPerContext() {
    assertTrue(engine.ensureContext("t", ContextType.Regular, true).trusted());
    assertFalse(engine.ensureContext("u", ContextType.Regular, false).trusted());
  }

  @Test
  void notInATrustedContextWhenNothingIsRunning() {
    assertFalse(engine.inTrustedContext());
    assertThrows(EmptyStackException.class, () -> engine.getCurrentContext());
  }

  @Test
  void evalPutsTheContextOnTheStackWhileItRuns() {
    var trusted = engine.ensureContext("t", ContextType.Regular, true);
    var untrusted = engine.ensureContext("u", ContextType.Regular, false);
    trusted.context().getBindings("js").putMember("probe", new TrustProbe());
    untrusted.context().getBindings("js").putMember("probe", new TrustProbe());

    assertTrue(trusted.eval("probe.trusted()").asBoolean());
    assertFalse(untrusted.eval("probe.trusted()").asBoolean());
    assertFalse(engine.inTrustedContext());
  }
}
