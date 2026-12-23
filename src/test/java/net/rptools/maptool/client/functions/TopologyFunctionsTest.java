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

import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.awt.Rectangle;
import java.awt.geom.Area;
import java.util.List;
import net.rptools.maptool.client.MapTool;
import net.rptools.maptool.client.MapToolVariableResolver;
import net.rptools.maptool.client.ui.MapToolFrame;
import net.rptools.maptool.model.Campaign;
import net.rptools.maptool.model.Token;
import net.rptools.maptool.model.Zone;
import net.rptools.maptool.model.library.addon.AddOnTestLibrary;
import net.rptools.parser.ParserException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/** Tests that the token topology getters follow the usual trust rule for looking up tokens. */
class TopologyFunctionsTest {
  private AddOnTestLibrary.MapToolMocks mocks;
  private Token token;
  private Object originalFrame;

  private void setUp(boolean trusted) {
    mocks = AddOnTestLibrary.mockMapTool(trusted);
    originalFrame = swapFrame(Mockito.mock(MapToolFrame.class));
    var campaign = new Campaign();
    Mockito.when(mocks.client().getCampaign()).thenReturn(campaign);
    var zone = new Zone();
    token = new Token();
    token.setName("Other");
    token.setMaskTopology(Zone.TopologyType.WALL_VBL, new Area(new Rectangle(0, 0, 10, 10)));
    zone.putToken(token);
    Mockito.when(mocks.client().getCurrentZone()).thenReturn(zone);
  }

  private static Object swapFrame(Object frame) {
    try {
      var field = MapTool.class.getDeclaredField("clientFrame");
      field.setAccessible(true);
      var original = field.get(null);
      field.set(null, frame);
      return original;
    } catch (ReflectiveOperationException e) {
      throw new IllegalStateException(e);
    }
  }

  @AfterEach
  void tearDown() {
    if (mocks != null) {
      swapFrame(originalFrame);
      mocks.close();
    }
  }

  private Object getTokenVBL(Object... args) throws ParserException {
    return Topology_Functions.getInstance()
        .childEvaluate(null, new MapToolVariableResolver(null), "getTokenVBL", List.of(args));
  }

  @Test
  void anUntrustedMacroCannotReadAnotherTokensTopologyById() {
    setUp(false);
    assertThrows(ParserException.class, () -> getTokenVBL(token.getId().toString()));
  }

  @Test
  void aTrustedMacroCanReadAnotherTokensTopologyById() throws Exception {
    setUp(true);
    assertNotEquals("[]", getTokenVBL(token.getId().toString()).toString());
  }
}
