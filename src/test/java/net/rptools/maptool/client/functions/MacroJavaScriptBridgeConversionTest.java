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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonParser;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.rptools.maptool.client.script.javascript.JSArray;
import net.rptools.maptool.client.script.javascript.JSObject;
import net.rptools.maptool.client.script.javascript.JSScriptEngine;
import net.rptools.maptool.client.script.javascript.JSScriptEngine.ContextType;
import net.rptools.maptool.client.script.javascript.api.JSAPIMapTool;
import org.graalvm.polyglot.Value;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Converting values between MacroScript, Java and JavaScript in {@link MacroJavaScriptBridge}. */
class MacroJavaScriptBridgeConversionTest {
  private final MacroJavaScriptBridge bridge = MacroJavaScriptBridge.getInstance();
  private JSScriptEngine engine;
  private JSScriptEngine.JSContext ns;

  @BeforeEach
  void setUp() {
    engine = JSScriptEngine.getInstance();
    engine.resetContexts();
    ns = engine.ensureContext("conversion", ContextType.Regular, true);
  }

  @AfterEach
  void tearDown() {
    engine.resetContexts();
  }

  private Value js(String script) {
    return ns.eval(script);
  }

  // Java to JavaScript

  @Test
  void jsonArraysBecomeJSArrays() {
    JsonElement json = JsonParser.parseString("[1, \"two\", [true]]");

    var result = assertInstanceOf(JSArray.class, bridge.HostObjectToJavaScriptType(json));

    assertEquals(3, result.size());
    assertEquals(1.0, result.get(0));
    assertEquals("two", result.get(1));
    assertEquals(true, assertInstanceOf(JSArray.class, result.get(2)).get(0));
  }

  @Test
  void jsonObjectsBecomeJSObjects() {
    JsonElement json = JsonParser.parseString("{\"a\": 1, \"b\": {\"c\": \"d\"}}");

    var result = assertInstanceOf(JSObject.class, bridge.HostObjectToJavaScriptType(json));

    assertEquals(1.0, result.get("a"));
    assertEquals("d", assertInstanceOf(JSObject.class, result.get("b")).get("c"));
  }

  @Test
  void jsonPrimitivesBecomeJavaPrimitives() {
    assertEquals(true, bridge.HostObjectToJavaScriptType(JsonParser.parseString("true")));
    assertEquals(2.5, bridge.HostObjectToJavaScriptType(JsonParser.parseString("2.5")));
    assertEquals(3.0, bridge.HostObjectToJavaScriptType(JsonParser.parseString("3")));
    assertEquals("s", bridge.HostObjectToJavaScriptType(JsonParser.parseString("\"s\"")));
    assertNull(bridge.HostObjectToJavaScriptType(JsonNull.INSTANCE));
  }

  @Test
  void wholeBigDecimalsBecomeLongsAndOthersDoubles() {
    assertEquals(5L, bridge.HostObjectToJavaScriptType(new BigDecimal("5")));
    assertEquals(5L, bridge.HostObjectToJavaScriptType(new BigDecimal("5.0")));
    assertEquals(2.5, bridge.HostObjectToJavaScriptType(new BigDecimal("2.5")));
  }

  @Test
  void otherObjectsAreLeftAlone() {
    var list = new ArrayList<>(List.of(1));

    assertSame(list, bridge.HostObjectToJavaScriptType(list));
    assertEquals("text", bridge.HostObjectToJavaScriptType("text"));
  }

  @Test
  void convertedJsonCanBeUsedFromAScript() {
    ns.context()
        .getBindings("js")
        .putMember(
            "data",
            bridge.HostObjectToJavaScriptType(
                JsonParser.parseString("{\"items\": [1, 2, 3], \"name\": \"n\"}")));

    assertEquals(3, js("data.items.length").asInt());
    assertEquals(2, js("data.items[1]").asInt());
    assertEquals("n", js("data.name").asString());
  }

  // Java to MacroScript

  @Test
  void javaNumbersBecomeBigDecimals() {
    assertEquals(BigDecimal.valueOf(3), bridge.HostObjectToMTScriptType(3, new ArrayList<>()));
    assertEquals(BigDecimal.valueOf(2.5), bridge.HostObjectToMTScriptType(2.5, new ArrayList<>()));
  }

  @Test
  void apiObjectsBecomeTheirSerializedName() {
    assertEquals("MapTool", bridge.HostObjectToMTScriptType(new JSAPIMapTool(), new ArrayList<>()));
  }

  @Test
  void listsAreConvertedElementByElement() {
    var result = bridge.HostObjectToMTScriptType(List.of(1, "two", 3.5), new ArrayList<>());

    assertEquals(List.of(BigDecimal.valueOf(1), "two", BigDecimal.valueOf(3.5)), result);
  }

  @Test
  void mapsAreConvertedKeyAndValue() {
    var map = new HashMap<Object, Object>();
    map.put("k", 1);
    map.put(2, List.of(3));

    var result = (Map<?, ?>) bridge.HostObjectToMTScriptType(map, new ArrayList<>());

    assertEquals(BigDecimal.valueOf(1), result.get("k"));
    assertEquals(List.of(BigDecimal.valueOf(3)), result.get(BigDecimal.valueOf(2)));
  }

  @Test
  void otherObjectsAreReturnedAsTheyAre() {
    assertEquals("text", bridge.HostObjectToMTScriptType("text", new ArrayList<>()));
    assertEquals(true, bridge.HostObjectToMTScriptType(true, new ArrayList<>()));
  }

  // JavaScript to MacroScript

  @Test
  void integersAreExactAndFractionsAreDoubles() {
    assertEquals(BigDecimal.valueOf(42), bridge.ValueToMTScriptType(js("42"), new ArrayList<>()));
    assertEquals(BigDecimal.valueOf(-7), bridge.ValueToMTScriptType(js("-7"), new ArrayList<>()));
    assertEquals(BigDecimal.valueOf(2.5), bridge.ValueToMTScriptType(js("2.5"), new ArrayList<>()));
    // A number that happens to be whole is an integer.
    assertEquals(BigDecimal.valueOf(3), bridge.ValueToMTScriptType(js("3.0"), new ArrayList<>()));
  }

  @Test
  void largeIntegersKeepTheirValue() {
    assertEquals(
        BigDecimal.valueOf(9007199254740991L),
        bridge.ValueToMTScriptType(js("9007199254740991"), new ArrayList<>()));
  }

  @Test
  void stringsAreStrings() {
    assertEquals("hello", bridge.ValueToMTScriptType(js("'hello'"), new ArrayList<>()));
    assertEquals("", bridge.ValueToMTScriptType(js("''"), new ArrayList<>()));
  }

  @Test
  void nullAndUndefinedAreEmptyStrings() {
    assertEquals("", bridge.ValueToMTScriptType(js("null"), new ArrayList<>()));
    assertEquals("", bridge.ValueToMTScriptType(js("undefined"), new ArrayList<>()));
  }

  @Test
  void booleansAreTheirText() {
    assertEquals("true", bridge.ValueToMTScriptType(js("true"), new ArrayList<>()));
    assertEquals("false", bridge.ValueToMTScriptType(js("false"), new ArrayList<>()));
  }

  @Test
  void arraysBecomeLists() {
    var result = bridge.ValueToMTScriptType(js("[1, 'a', [2.5]]"), new ArrayList<>());

    assertEquals(List.of(BigDecimal.valueOf(1), "a", List.of(BigDecimal.valueOf(2.5))), result);
  }

  @Test
  void objectsBecomeMaps() {
    var result =
        (Map<?, ?>) bridge.ValueToMTScriptType(js("({a: 1, b: {c: 'd'}})"), new ArrayList<>());

    assertEquals(BigDecimal.valueOf(1), result.get("a"));
    assertEquals(Map.of("c", "d"), result.get("b"));
  }

  @Test
  void arraysWithExtraPropertiesAreStillLists() {
    var result =
        bridge.ValueToMTScriptType(js("var a = [1, 2]; a.extra = 'x'; a"), new ArrayList<>());

    assertEquals(List.of(BigDecimal.valueOf(1), BigDecimal.valueOf(2)), result);
  }

  @Test
  void cyclesAreCutOff() {
    var result = bridge.ValueToMTScriptType(js("var a = [1]; a.push(a); a"), new ArrayList<>());

    assertEquals(List.of(BigDecimal.valueOf(1), "[[...]]"), result);
  }

  @Test
  void cyclicObjectsAreCutOff() {
    var result =
        (Map<?, ?>)
            bridge.ValueToMTScriptType(js("var o = {n: 1}; o.self = o; o"), new ArrayList<>());

    assertEquals(BigDecimal.valueOf(1), result.get("n"));
    assertEquals("[[...]]", result.get("self"));
  }

  @Test
  void hostObjectsAreUnwrapped() {
    ns.context().getBindings("js").putMember("hostList", new ArrayList<>(List.of(1, 2)));

    var result = bridge.ValueToMTScriptType(js("hostList"), new ArrayList<>());

    assertEquals(List.of(BigDecimal.valueOf(1), BigDecimal.valueOf(2)), result);
  }

  @Test
  void apiObjectsAreTheirName() {
    assertEquals("MapTool", bridge.ValueToMTScriptType(js("MapTool"), new ArrayList<>()));
  }

  @Test
  void scalarResultsAreNotConvertedToJson() {
    assertEquals(BigDecimal.valueOf(5), bridge.JavaScriptToMTScriptType(js("5")));
    assertEquals("s", bridge.JavaScriptToMTScriptType(js("'s'")));
  }

  @Test
  void structuredResultsAreConvertedToJson() {
    var list = (String) bridge.JavaScriptToMTScriptType(js("[1, 'two', {three: 3}]"));
    var object = (String) bridge.JavaScriptToMTScriptType(js("({a: 1, b: [2]})"));

    assertEquals(
        JsonParser.parseString("[1, \"two\", {\"three\": 3}]"), JsonParser.parseString(list));
    assertEquals(JsonParser.parseString("{\"a\": 1, \"b\": [2]}"), JsonParser.parseString(object));
  }

  @Test
  void jsonSurvivesARoundTripThroughJavaScript() {
    String original =
        "{\"name\": \"token\", \"tags\": [\"a\", \"b\"], \"stats\": {\"hp\": 10, \"ratio\": 0.5},"
            + " \"nested\": [[1, 2], [3]], \"flag\": \"true\"}";
    ns.context()
        .getBindings("js")
        .putMember("input", bridge.HostObjectToJavaScriptType(JsonParser.parseString(original)));

    var result = (String) bridge.JavaScriptToMTScriptType(js("input"));

    assertEquals(JsonParser.parseString(original), JsonParser.parseString(result));
  }

  @Test
  void emptyStructuresConvert() {
    assertEquals("[]", ((String) bridge.JavaScriptToMTScriptType(js("[]"))).replaceAll("\\s", ""));
    assertEquals(
        "{}", ((String) bridge.JavaScriptToMTScriptType(js("({})"))).replaceAll("\\s", ""));
    assertTrue(((String) bridge.JavaScriptToMTScriptType(js("[]"))).startsWith("["));
  }
}
