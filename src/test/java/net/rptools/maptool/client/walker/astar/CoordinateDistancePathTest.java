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
package net.rptools.maptool.client.walker.astar;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

import java.util.Optional;
import java.util.Set;
import net.rptools.maptool.client.MapTool;
import net.rptools.maptool.client.functions.TokenLocationFunctions;
import net.rptools.maptool.client.ui.MapToolFrame;
import net.rptools.maptool.client.ui.zone.DesktopPathInputs;
import net.rptools.maptool.client.walker.CalculationInputs;
import net.rptools.maptool.client.walker.WalkerMetric;
import net.rptools.maptool.model.CellPoint;
import net.rptools.maptool.model.SquareGrid;
import net.rptools.maptool.model.Token;
import net.rptools.maptool.model.Zone;
import net.rptools.maptool.model.player.LocalPlayer;
import net.rptools.maptool.server.ServerPolicy;
import org.junit.jupiter.api.Test;

class CoordinateDistancePathTest {
  @Test
  void coordinateMacroWithNoRendererMatchesTheWaypointAndIndependentLeg() throws Exception {
    var zone = new Zone();
    var grid = new SquareGrid();
    grid.setSize(10);
    zone.setGrid(grid);
    zone.setUnitsPerCell(1);
    var token = new Token();
    token.setSnapToGrid(true);
    token.setSnapToScale(true);
    token.setWidth(10);
    token.setHeight(10);
    zone.putToken(token);
    var start = new CellPoint(0, 0);
    var goal = new CellPoint(2, 2);
    var metric = WalkerMetric.ONE_TWO_ONE;
    var frame = mock(MapToolFrame.class);
    var player = mock(LocalPlayer.class);
    var getDistance =
        TokenLocationFunctions.class.getDeclaredMethod(
            "getDistance",
            Zone.class,
            Token.class,
            int.class,
            int.class,
            boolean.class,
            String.class,
            boolean.class);
    getDistance.setAccessible(true);

    try (var walker = new AStarSquareEuclideanWalker(zone, metric);
        var mapTool = mockStatic(MapTool.class)) {
      mapTool.when(MapTool::getFrame).thenReturn(frame);
      mapTool.when(MapTool::getServerPolicy).thenReturn(mock(ServerPolicy.class));
      mapTool.when(MapTool::getPlayer).thenReturn(player);
      var macroDistance =
          (double)
              getDistance.invoke(
                  TokenLocationFunctions.getInstance(),
                  zone,
                  token,
                  2,
                  2,
                  true,
                  metric.name(),
                  false);
      walker.setWaypoints(() -> DesktopPathInputs.unrestricted(walker.getZone()), start, goal);
      assertEquals(3.0, macroDistance);
      assertEquals(walker.getDistance(), macroDistance);
      var waypointCells = walker.getPath().getCellPath();
      mapTool.clearInvocations();

      var context =
          new CalculationInputs(
              new Object(),
              null,
              Optional.empty(),
              false,
              Set.of(),
              System.currentTimeMillis(),
              10000,
              null);
      assertEquals(waypointCells, walker.calculatePath(start, new CellPoint(2, 2), context));
      assertEquals(macroDistance, walker.getDistance());
      mapTool.verifyNoInteractions();
    }
  }
}
