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

import com.google.gson.JsonArray;
import com.google.gson.JsonParser;
import java.math.BigDecimal;
import java.util.List;
import net.rptools.maptool.client.MapToolVariableResolver;
import net.rptools.maptool.client.script.javascript.JSScriptEngine;
import net.rptools.maptool.client.script.javascript.JSScriptEngine.ContextType;
import net.rptools.maptool.model.library.LibraryManager;
import net.rptools.maptool.model.library.LibraryNotValidException;
import net.rptools.maptool.model.library.addon.AddOnTestLibrary;
import net.rptools.parser.ParserException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The {@code js.*} MacroScript functions. */
class MacroJavaScriptBridgeTest {
  private AddOnTestLibrary.MapToolMocks mocks;
  private JSScriptEngine engine;

  @BeforeAll
  static void installLibProtocol() {
    System.setProperty("java.protocol.handler.pkgs", "net.rptools.maptool.test.protocol");
  }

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

  private void trusted(boolean trusted) {
    org.mockito.Mockito.when(mocks.parser().isMacroTrusted()).thenReturn(trusted);
  }

  private Object call(String function, Object... args) throws ParserException {
    return MacroJavaScriptBridge.getInstance()
        .childEvaluate(null, new MapToolVariableResolver(null), function, List.of(args));
  }

  // js.eval

  @Test
  void evalReturnsTheResultOfAnAnonymousScript() throws Exception {
    assertEquals(BigDecimal.valueOf(3), call("js.eval", "return 1 + 2;"));
    assertEquals("text", call("js.eval", "return 'te' + 'xt';"));
  }

  @Test
  void evalDoesNotKeepState() throws Exception {
    call("js.eval", "globalThis.kept = 1;");

    assertEquals("undefined", call("js.eval", "return typeof kept;"));
  }

  @Test
  void evalPassesItsExtraArgumentsToTheScript() throws Exception {
    // MacroScript numbers arrive as integers when they are whole.
    assertEquals(
        BigDecimal.valueOf(5),
        call("js.eval", "return args[0] + args[1];", new BigDecimal("2"), new BigDecimal("3")));
    assertEquals("ab", call("js.eval", "return args[0] + args[1];", "a", "b"));
  }

  @Test
  void evalConvertsFractionalArgumentsToDoubles() throws Exception {
    assertEquals(
        BigDecimal.valueOf(2.5), call("js.eval", "return args[0] * 2;", new BigDecimal("1.25")));
  }

  @Test
  void callingArgumentsAreRemovedWhenTheScriptEnds() throws Exception {
    call("js.eval", "return args.length;", "x");
    assertTrue(MacroJavaScriptBridge.getInstance().getCallingArgs().isEmpty());

    assertThrows(ParserException.class, () -> call("js.eval", "throw new Error('x');", "y"));
    assertTrue(MacroJavaScriptBridge.getInstance().getCallingArgs().isEmpty());
  }

  @Test
  void evalReturnsStructuredResultsAsJson() throws Exception {
    var result = (String) call("js.eval", "return [1, 'two', {three: 3}];");

    var array = JsonParser.parseString(result).getAsJsonArray();
    assertEquals(1, array.get(0).getAsInt());
    assertEquals("two", array.get(1).getAsString());
    assertEquals(3, array.get(2).getAsJsonObject().get("three").getAsInt());

    var object = JsonParser.parseString((String) call("js.eval", "return {a: 1, b: [true]};"));
    assertEquals(1, object.getAsJsonObject().get("a").getAsInt());
    assertTrue(object.getAsJsonObject().get("b").getAsJsonArray().get(0).getAsBoolean());
  }

  @Test
  void evalReportsScriptErrorsAsParserExceptions() {
    var e = assertThrows(ParserException.class, () -> call("js.eval", "return nothing();"));

    assertTrue(e.getMessage().contains("nothing is not defined"), e.getMessage());
  }

  @Test
  void evalChecksItsArgumentCount() {
    assertThrows(ParserException.class, () -> call("js.eval"));
  }

  // js.evalNS

  @Test
  void evalNSKeepsStateInTheNamespace() throws Exception {
    call("js.evalNS", "ns", "var total = 40;");

    assertEquals(BigDecimal.valueOf(42), call("js.evalNS", "ns", "total + 2"));
  }

  @Test
  void evalNSNamespacesAreSeparate() throws Exception {
    call("js.evalNS", "one", "var v = 1;");

    assertEquals("undefined", call("js.evalNS", "two", "typeof v"));
  }

  @Test
  void evalNSPassesArgumentsAfterTheScript() throws Exception {
    assertEquals("x!", call("js.evalNS", "ns", "MTScript.getMTScriptCallingArgs()[0] + '!'", "x"));
  }

  @Test
  void evalNSCreatesTrustedNamespacesForTrustedMacros() throws Exception {
    call("js.evalNS", "ns", "1");

    assertTrue(engine.getContext("ns", ContextType.Regular).orElseThrow().trusted());
  }

  @Test
  void evalNSCreatesUntrustedNamespacesForUntrustedMacros() throws Exception {
    trusted(false);

    call("js.evalNS", "ns", "1");

    assertFalse(engine.getContext("ns", ContextType.Regular).orElseThrow().trusted());
  }

  @Test
  void anUntrustedMacroCannotUseATrustedNamespace() throws Exception {
    call("js.evalNS", "ns", "var secret = 1;");
    trusted(false);

    assertThrows(ParserException.class, () -> call("js.evalNS", "ns", "secret"));
  }

  @Test
  void aTrustedMacroCanUseAnUntrustedNamespace() throws Exception {
    trusted(false);
    call("js.evalNS", "ns", "var v = 7;");
    trusted(true);

    assertEquals(BigDecimal.valueOf(7), call("js.evalNS", "ns", "v"));
  }

  @Test
  void evalNSDoesNotReachAddOnContexts() throws Exception {
    var addOn = engine.ensureContext("addon:test.x", ContextType.AddOn, true);
    addOn.eval("var privateState = 1;");

    // The name is looked up among the regular namespaces, which is a different, empty one.
    assertEquals("undefined", call("js.evalNS", "addon:test.x", "typeof privateState"));
  }

  // js.createNS, js.removeNS, js.listNS

  @Test
  void createNSMakesANamespace() throws Exception {
    assertEquals("created", call("js.createNS", "made"));

    assertTrue(engine.getContext("made", ContextType.Regular).isPresent());
  }

  @Test
  void createNSDefaultsToTheTrustOfTheMacro() throws Exception {
    call("js.createNS", "trustedByDefault");
    trusted(false);
    call("js.createNS", "untrustedByDefault");

    assertTrue(engine.getContext("trustedByDefault", ContextType.Regular).orElseThrow().trusted());
    assertFalse(
        engine.getContext("untrustedByDefault", ContextType.Regular).orElseThrow().trusted());
  }

  @Test
  void aTrustedMacroAlwaysCreatesATrustedNamespaceWhateverTheFlag() throws Exception {
    // The flag only matters to untrusted macros, which can only ask for an untrusted namespace.
    call("js.createNS", "flaggedOff", BigDecimal.ZERO);
    call("js.createNS", "flaggedOn", BigDecimal.ONE);

    assertTrue(engine.getContext("flaggedOff", ContextType.Regular).orElseThrow().trusted());
    assertTrue(engine.getContext("flaggedOn", ContextType.Regular).orElseThrow().trusted());
  }

  @Test
  void anUntrustedMacroCreatesAnUntrustedNamespace() throws Exception {
    trusted(false);

    call("js.createNS", "untrusted", BigDecimal.ZERO);

    assertFalse(engine.getContext("untrusted", ContextType.Regular).orElseThrow().trusted());
  }

  @Test
  void aTrustedMacroReplacesAnExistingNamespace() throws Exception {
    call("js.evalNS", "ns", "var old = 1;");

    call("js.createNS", "ns");

    assertEquals("undefined", call("js.evalNS", "ns", "typeof old"));
  }

  @Test
  void anUntrustedMacroCannotReplaceAnExistingNamespace() throws Exception {
    call("js.evalNS", "ns", "var old = 1;");
    trusted(false);

    assertThrows(ParserException.class, () -> call("js.createNS", "ns"));
    trusted(true);
    assertEquals(BigDecimal.ONE, call("js.evalNS", "ns", "old"));
  }

  @Test
  void anUntrustedMacroCannotCreateATrustedNamespace() {
    trusted(false);

    assertThrows(ParserException.class, () -> call("js.createNS", "ns", BigDecimal.ONE));
  }

  @Test
  void removeNSRemovesANamespace() throws Exception {
    call("js.evalNS", "ns", "var v = 1;");

    assertEquals("removed", call("js.removeNS", "ns"));

    assertTrue(engine.getContext("ns", ContextType.Regular).isEmpty());
  }

  @Test
  void removeNSOfAMissingNamespaceIsHarmless() throws Exception {
    assertEquals("removed", call("js.removeNS", "never-existed"));
  }

  @Test
  void anUntrustedMacroCannotRemoveATrustedNamespace() throws Exception {
    call("js.createNS", "ns", BigDecimal.ONE);
    trusted(false);

    assertThrows(ParserException.class, () -> call("js.removeNS", "ns"));
    assertTrue(engine.getContext("ns", ContextType.Regular).isPresent());
  }

  @Test
  void removeNSDoesNotReachAddOnContexts() throws Exception {
    engine.ensureContext("addon:test.x", ContextType.AddOn, true);

    call("js.removeNS", "addon:test.x");

    assertTrue(engine.getContext("addon:test.x", ContextType.AddOn).isPresent());
  }

  @Test
  void listNSListsRegularNamespacesInOrder() throws Exception {
    call("js.createNS", "b", BigDecimal.ONE);
    trusted(false);
    call("js.createNS", "a", BigDecimal.ZERO);
    engine.ensureContext("addon:test.hidden", ContextType.AddOn, true);

    var list = (JsonArray) call("js.listNS");

    assertEquals(2, list.size());
    assertEquals("a", list.get(0).getAsJsonObject().get("name").getAsString());
    assertFalse(list.get(0).getAsJsonObject().get("trusted").getAsBoolean());
    assertEquals("b", list.get(1).getAsJsonObject().get("name").getAsString());
    assertTrue(list.get(1).getAsJsonObject().get("trusted").getAsBoolean());
  }

  @Test
  void listNSIsEmptyWithNoNamespaces() throws Exception {
    assertEquals(0, ((JsonArray) call("js.listNS")).size());
  }

  // js.evalURI

  @Test
  void evalURIRunsAScriptFromAnAddOn() throws Exception {
    try (var lib =
        AddOnTestLibrary.builder(AddOnTestLibrary.uniqueNamespace("evaluri"))
            .allowsUriAccess(true)
            .file("public/script.js", "var fromAddOn = 11; fromAddOn * 2")
            .build()) {
      var manager = new LibraryManager();
      assertTrue(manager.registerAddOnLibrary(lib.library()));
      try {
        assertEquals(
            BigDecimal.valueOf(22),
            call("js.evalURI", "uriNs", "lib://" + lib.namespace() + "/script.js"));
        assertEquals(BigDecimal.valueOf(11), call("js.evalNS", "uriNs", "fromAddOn"));
      } finally {
        manager.deregisterAddOnLibraryLocally(lib.namespace());
      }
    }
  }

  @Test
  void evalURIRefusesAddOnsThatDoNotAllowUriAccess() throws Exception {
    try (var lib =
        AddOnTestLibrary.builder(AddOnTestLibrary.uniqueNamespace("evaluri-no"))
            .allowsUriAccess(false)
            .file("public/script.js", "1")
            .build()) {
      var manager = new LibraryManager();
      assertTrue(manager.registerAddOnLibrary(lib.library()));
      try {
        // The permission error is not turned into a ParserException.
        assertThrows(
            LibraryNotValidException.class,
            () -> call("js.evalURI", "uriNs", "lib://" + lib.namespace() + "/script.js"));
      } finally {
        manager.deregisterAddOnLibraryLocally(lib.namespace());
      }
    }
  }

  @Test
  void evalURIRefusesModuleFiles() throws Exception {
    try (var lib =
        AddOnTestLibrary.builder(AddOnTestLibrary.uniqueNamespace("evaluri-mod"))
            .allowsUriAccess(true)
            .file("modules/index.mjs", "export const a = 1;")
            .build()) {
      var manager = new LibraryManager();
      assertTrue(manager.registerAddOnLibrary(lib.library()));
      try {
        assertThrows(
            ParserException.class,
            () -> call("js.evalURI", "uriNs", "lib://" + lib.namespace() + "/modules/index.mjs"));
      } finally {
        manager.deregisterAddOnLibraryLocally(lib.namespace());
      }
    }
  }

  @Test
  void evalURIRefusesAnUnknownLibrary() {
    assertThrows(
        ParserException.class, () -> call("js.evalURI", "uriNs", "lib://test.nothing/a.js"));
  }

  @Test
  void evalURIRefusesAMalformedUrl() {
    assertThrows(ParserException.class, () -> call("js.evalURI", "uriNs", "not a url"));
  }
}
