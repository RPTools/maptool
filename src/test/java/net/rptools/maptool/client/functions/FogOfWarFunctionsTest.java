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

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import net.rptools.maptool.client.MapTool;
import net.rptools.maptool.client.MapToolMacroContext;
import net.rptools.maptool.client.macro.MacroLocationFactory;
import net.rptools.parser.ParserException;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class FogOfWarFunctionsTest {

  @ParameterizedTest
  @ValueSource(strings = {"toggleFoW", "exposeFogAtWaypoints"})
  void currentMapOnlyFunctionsRejectExtraParameters(String functionName) {
    var parser = MapTool.getParser();
    try (var ignored =
        parser.enterContext(
            new MapToolMacroContext(
                "test", MacroLocationFactory.getInstance().createChatLocation(), true))) {
      var e =
          assertThrows(
              ParserException.class,
              () ->
                  FogOfWarFunctions.getInstance()
                      .childEvaluate(null, null, functionName, List.of("blah")));
      assertTrue(
          e.getMessage().contains("no more than 0 parameters"),
          "Unexpected message: " + e.getMessage());
    }
  }
}
