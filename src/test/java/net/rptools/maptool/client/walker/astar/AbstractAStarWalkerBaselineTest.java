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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

import java.util.List;
import net.rptools.maptool.client.MapTool;
import net.rptools.maptool.client.ui.MapToolFrame;
import net.rptools.maptool.client.walker.WalkerMetric;
import net.rptools.maptool.model.CellPoint;
import net.rptools.maptool.model.SquareGrid;
import net.rptools.maptool.model.Zone;
import net.rptools.maptool.model.player.LocalPlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

class AbstractAStarWalkerBaselineTest {

  private MockedStatic<MapTool> mapTool;

  @BeforeEach
  void installMapToolContext() {
    // The app frame exists, but this empty zone has no renderer.
    var frame = mock(MapToolFrame.class);
    var player = mock(LocalPlayer.class);
    mapTool = mockStatic(MapTool.class);
    mapTool.when(MapTool::getFrame).thenReturn(frame);
    mapTool.when(MapTool::getPlayer).thenReturn(player);
  }

  @AfterEach
  void closeMapToolContext() {
    if (mapTool != null) {
      mapTool.close();
    }
  }

  @Test
  void straightPathHasExpectedCellsAndCost() {
    try (var walker = walker(WalkerMetric.ONE_ONE_ONE)) {
      walker.setWaypoints(new CellPoint(0, 0), new CellPoint(3, 0));

      var path = walker.getPath();

      assertEquals(
          List.of(
              new CellPoint(0, 0), new CellPoint(1, 0), new CellPoint(2, 0), new CellPoint(3, 0)),
          path.getCellPath());
      assertEquals(3.0, walker.getDistance());
      assertFalse(path.getCellPath().getLast().isAStarCanceled());
    }
  }

  @Test
  void diagonalPathPreservesOneTwoOneDistanceAndLegParity() {
    try (var walker = walker(WalkerMetric.ONE_TWO_ONE)) {
      walker.setWaypoints(new CellPoint(0, 0), new CellPoint(1, 1));
      assertEquals(1.0, walker.getDistance());

      walker.addWaypoints(new CellPoint(2, 2));

      assertEquals(3.0, walker.getDistance());
      assertEquals(new CellPoint(2, 2), walker.getLastPoint());
    }
  }

  @Test
  void sameCellPathHasZeroDistance() {
    try (var walker = walker(WalkerMetric.ONE_ONE_ONE)) {
      walker.setWaypoints(new CellPoint(2, 2), new CellPoint(2, 2));

      assertEquals(0.0, walker.getDistance());
      assertEquals(List.of(new CellPoint(2, 2)), walker.getPath().getCellPath());
    }
  }

  private static AStarSquareEuclideanWalker walker(WalkerMetric metric) {
    var zone = new Zone();
    zone.setGrid(new SquareGrid());
    zone.setUnitsPerCell(1);
    return new AStarSquareEuclideanWalker(zone, metric);
  }
}
