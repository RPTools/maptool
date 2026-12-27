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
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.awt.geom.Area;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import net.rptools.maptool.client.MapTool;
import net.rptools.maptool.client.ui.MapToolFrame;
import net.rptools.maptool.client.ui.zone.DesktopPathInputs;
import net.rptools.maptool.client.ui.zone.PlayerView;
import net.rptools.maptool.client.ui.zone.ZoneView;
import net.rptools.maptool.client.ui.zone.renderer.ZoneRenderer;
import net.rptools.maptool.client.ui.zone.vbl.MovementBlockingTopology;
import net.rptools.maptool.client.walker.CalculationInputs;
import net.rptools.maptool.client.walker.WalkerMetric;
import net.rptools.maptool.model.CellPoint;
import net.rptools.maptool.model.SquareGrid;
import net.rptools.maptool.model.Token.TerrainModifierOperation;
import net.rptools.maptool.model.Zone;
import net.rptools.maptool.model.player.LocalPlayer;
import net.rptools.maptool.server.ServerPolicy;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

class AbstractAStarWalkerBaselineTest {

  private MockedStatic<MapTool> mapTool;

  private MapToolFrame frame;

  @BeforeEach
  void installMapToolContext() {
    // The app frame exists, but this empty zone has no renderer.
    frame = mock(MapToolFrame.class);
    var player = mock(LocalPlayer.class);
    mapTool = mockStatic(MapTool.class);
    mapTool.when(MapTool::getFrame).thenReturn(frame);
    mapTool.when(MapTool::getServerPolicy).thenReturn(mock(ServerPolicy.class));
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
      walker.setWaypoints(
          () -> DesktopPathInputs.unrestricted(walker.getZone()),
          new CellPoint(0, 0),
          new CellPoint(3, 0));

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
      walker.setWaypoints(
          () -> DesktopPathInputs.unrestricted(walker.getZone()),
          new CellPoint(0, 0),
          new CellPoint(1, 1));
      assertEquals(1.0, walker.getDistance());

      walker.addWaypoints(
          () -> DesktopPathInputs.unrestricted(walker.getZone()), new CellPoint(2, 2));

      assertEquals(3.0, walker.getDistance());
      assertEquals(new CellPoint(2, 2), walker.getLastPoint());
    }
  }

  @Test
  void sameCellPathHasZeroDistance() {
    try (var walker = walker(WalkerMetric.ONE_ONE_ONE)) {
      walker.setWaypoints(
          () -> DesktopPathInputs.unrestricted(walker.getZone()),
          new CellPoint(2, 2),
          new CellPoint(2, 2));

      assertEquals(0.0, walker.getDistance());
      assertEquals(List.of(new CellPoint(2, 2)), walker.getPath().getCellPath());
    }
  }

  @Test
  void topologyRefreshesOnlyAfterInvalidation() {
    var zone = spy(squareZone());
    attachRenderer(zone);
    try (var walker = new AStarSquareEuclideanWalker(zone, WalkerMetric.ONE_ONE_ONE)) {
      walker.setWaypoints(
          () -> DesktopPathInputs.unrestricted(walker.getZone()),
          new CellPoint(0, 0),
          new CellPoint(1, 0));
      walker.setWaypoints(
          () -> DesktopPathInputs.unrestricted(walker.getZone()),
          new CellPoint(0, 0),
          new CellPoint(1, 0));

      verify(zone).getMasks(anySet(), isNull());

      zone.replaceWalls(zone.getWalls());
      walker.setWaypoints(
          () -> DesktopPathInputs.unrestricted(walker.getZone()),
          new CellPoint(0, 0),
          new CellPoint(1, 0));

      verify(zone, times(2)).getMasks(anySet(), isNull());
    }
  }

  @Test
  void changedFogClearsCachedBlockedMove() {
    var zone = squareZone();
    zone.setHasFog(true);
    var renderer = attachRenderer(zone);
    var zoneView = mock(ZoneView.class);
    var playerView = mock(PlayerView.class);
    when(renderer.getZoneView()).thenReturn(zoneView);
    when(renderer.getPlayerView()).thenReturn(playerView);

    var start = new CellPoint(0, 0);
    var goal = new CellPoint(1, 0);
    var startBounds = zone.getGrid().getBounds(start);
    var goalBounds = zone.getGrid().getBounds(goal);
    var restricted = new Area(startBounds);
    var expanded = new Area(startBounds.union(goalBounds));
    when(zoneView.getVisibility(playerView))
        .thenReturn(
            new ZoneView.Visibility(new Area(), restricted, new Area(), new Area()),
            new ZoneView.Visibility(new Area(), restricted, new Area(), new Area()),
            new ZoneView.Visibility(new Area(), expanded, new Area(), new Area()));

    try (var walker = new AStarSquareEuclideanWalker(zone, WalkerMetric.ONE_ONE_ONE)) {
      walker.setWaypoints(
          () -> DesktopPathInputs.unrestricted(walker.getZone()), start, new CellPoint(0, 0));
      walker.replaceLastWaypoint(
          () -> DesktopPathInputs.forLeg(zone, true, Set.of(TerrainModifierOperation.NONE), null),
          goal);
      assertTrue(walker.getBlockedMoves().get(goal).contains(start));

      walker.replaceLastWaypoint(
          () -> DesktopPathInputs.forLeg(zone, true, Set.of(TerrainModifierOperation.NONE), null),
          new CellPoint(1, 0));

      assertEquals(List.of(start, new CellPoint(1, 0)), walker.getPath().getCellPath());
      assertEquals(1.0, walker.getDistance());
      assertFalse(walker.getBlockedMoves().getOrDefault(goal, Set.of()).contains(start));
    }
  }

  @Test
  void explicitInputsReuseTopologyOnlyForTheSameRevisionAndDistinguishEmptyFog() {
    var zone = squareZone();
    var revisionsBuilt = new AtomicInteger();
    Supplier<MovementBlockingTopology> topology =
        () -> {
          revisionsBuilt.incrementAndGet();
          return new MovementBlockingTopology();
        };
    var revision = new Object();
    var start = new CellPoint(0, 0);
    try (var walker = new AStarSquareEuclideanWalker(zone, WalkerMetric.ONE_ONE_ONE)) {
      var goal = new CellPoint(1, 0);
      var hidden =
          new CalculationInputs(
              revision,
              topology,
              Optional.of(new Area()),
              true,
              Set.of(),
              System.currentTimeMillis(),
              10000,
              null);
      walker.calculatePath(start, goal, hidden);
      assertTrue(goal.isAStarCanceled());

      goal = new CellPoint(1, 0);
      var unrestricted =
          new CalculationInputs(
              revision,
              topology,
              Optional.empty(),
              true,
              Set.of(),
              System.currentTimeMillis(),
              10000,
              null);
      assertEquals(List.of(start, goal), walker.calculatePath(start, goal, unrestricted));
      assertFalse(goal.isAStarCanceled());
      assertEquals(1, revisionsBuilt.get());

      var changed =
          new CalculationInputs(
              new Object(),
              topology,
              Optional.empty(),
              true,
              Set.of(),
              System.currentTimeMillis(),
              10000,
              null);
      walker.calculatePath(start, goal, changed);
      assertEquals(2, revisionsBuilt.get());
    }
    mapTool.verifyNoInteractions();
  }

  @Test
  void explicitCalculationCountsTimeElapsedBeforeTheCall() {
    var zone = squareZone();
    var start = new CellPoint(0, 0);
    var goal = new CellPoint(1, 0);
    var expired =
        new CalculationInputs(
            new Object(),
            MovementBlockingTopology::new,
            Optional.empty(),
            true,
            Set.of(),
            System.currentTimeMillis() - 10000,
            5000,
            null);

    try (var walker = new AStarSquareEuclideanWalker(zone, WalkerMetric.ONE_ONE_ONE)) {
      walker.calculatePath(start, goal, expired);

      assertTrue(goal.isAStarCanceled());
      assertEquals(0.0, walker.getDistance());
    }
    mapTool.verifyNoInteractions();
  }

  @Test
  void sharedInputsSnapshotMutableFogAndDeliverOptionalDiagnostics() {
    var zone = squareZone();
    var start = new CellPoint(0, 0);
    var goal = new CellPoint(1, 0);
    var exposed = new Area(zone.getGrid().getBounds(start));
    var nodes = new ArrayList<CalculationInputs.SearchNode>();
    var revision = new Object();
    try (var walker = new AStarSquareEuclideanWalker(zone, WalkerMetric.NO_DIAGONALS)) {
      var restricted =
          new CalculationInputs(
              revision,
              MovementBlockingTopology::new,
              Optional.of(exposed),
              true,
              Set.of(),
              System.currentTimeMillis(),
              10000,
              nodes::add);
      walker.calculatePath(start, goal, restricted);
      assertTrue(goal.isAStarCanceled());
      assertTrue(nodes.isEmpty());

      var freshGoal = new CellPoint(1, 0);
      exposed.add(new Area(zone.getGrid().getBounds(freshGoal)));
      var expanded =
          new CalculationInputs(
              revision,
              MovementBlockingTopology::new,
              Optional.of(exposed),
              true,
              Set.of(),
              System.currentTimeMillis(),
              10000,
              nodes::add);
      assertEquals(List.of(start, freshGoal), walker.calculatePath(start, freshGoal, expanded));
      assertFalse(freshGoal.isAStarCanceled());
      assertTrue(nodes.stream().anyMatch(node -> node.cell().x() == 1 && node.cost() == 1));
    }
    mapTool.verifyNoInteractions();
  }

  private ZoneRenderer attachRenderer(Zone zone) {
    var renderer = mock(ZoneRenderer.class);
    var serverPolicy = mock(ServerPolicy.class);
    when(frame.getZoneRenderer(zone)).thenReturn(renderer);
    mapTool.when(MapTool::getServerPolicy).thenReturn(serverPolicy);
    return renderer;
  }

  private static AStarSquareEuclideanWalker walker(WalkerMetric metric) {
    return new AStarSquareEuclideanWalker(squareZone(), metric);
  }

  private static Zone squareZone() {
    var zone = new Zone();
    zone.setGrid(new SquareGrid());
    zone.setUnitsPerCell(1);
    return zone;
  }
}
