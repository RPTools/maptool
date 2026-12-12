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
package net.rptools.maptool.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import net.rptools.maptool.language.I18N;
import net.rptools.parser.ParserException;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

public class MapToolVariableResolverTest {

  @ParameterizedTest
  @ValueSource(
      strings = {
        "state.Dead",
        "bar.Health",
        "token.halo",
        "token.name",
        "token.gm_name",
        "token.label",
        "token.visible",
        "token.init",
        "token.initHold"
      })
  public void testSetTokenVariableWithoutTokenThrowsParserException(String varname) {
    var resolver = new MapToolVariableResolver(null);
    ParserException e =
        assertThrows(ParserException.class, () -> resolver.setVariable(varname, BigDecimal.ONE));
    assertEquals(I18N.getText("lineParser.noTokenToSet", varname), e.getMessage());
  }
}
