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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.awt.geom.Area;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import net.rptools.maptool.client.MapTool;
import net.rptools.maptool.client.ui.MapToolFrame;
import net.rptools.maptool.client.ui.zone.DesktopPathInputs;
import net.rptools.maptool.client.ui.zone.renderer.ZoneRenderer;
import net.rptools.maptool.client.ui.zone.vbl.MovementBlockingTopology;
import net.rptools.maptool.client.walker.CalculationInputs;
import net.rptools.maptool.client.walker.WalkerMetric;
import net.rptools.maptool.model.CellPoint;
import net.rptools.maptool.model.SquareGrid;
import net.rptools.maptool.model.Zone;
import net.rptools.maptool.model.player.LocalPlayer;
import net.rptools.maptool.server.ServerPolicy;
import org.junit.jupiter.api.Test;

class TopologyCacheTest {
  @Test
  void policyChangeRebuildsAndEquivalentRequestsReuse() {
    var zone = spy(squareZone());
    zone.getGrid().setZone(zone);
    addMask(zone, Zone.TopologyType.WALL_VBL);
    var frame = mock(MapToolFrame.class);
    var renderer = mock(ZoneRenderer.class);
    when(frame.getZoneRenderer(zone)).thenReturn(renderer);
    var policy = new ServerPolicy();
    policy.setVblBlocksMove(false);
    var player = mock(LocalPlayer.class);
    try (var mapTool = mockStatic(MapTool.class);
        var walker = walker(zone)) {
      mapTool.when(MapTool::getFrame).thenReturn(frame);
      mapTool.when(MapTool::getPlayer).thenReturn(player);
      mapTool.when(MapTool::getServerPolicy).thenReturn(policy);
      assertFalse(blocked(walker, DesktopPathInputs.forLeg(zone, true, Set.of(), null)));
      policy.setVblBlocksMove(true);
      assertTrue(blocked(walker, DesktopPathInputs.forLeg(zone, true, Set.of(), null)));
      assertTrue(blocked(walker, DesktopPathInputs.forLeg(zone, true, Set.of(), null)));
      verify(zone).getMasks(Set.of(Zone.TopologyType.MBL), null);
      verify(zone).getMasks(EnumSet.allOf(Zone.TopologyType.class), null);
    }
  }

  @Test
  void rendererLossStillRefreshesZoneGeometryAndRecoveryReusesIt() {
    var zone = spy(squareZone());
    zone.getGrid().setZone(zone);
    var frame = mock(MapToolFrame.class);
    var renderer = mock(ZoneRenderer.class);
    when(frame.getZoneRenderer(zone)).thenReturn(renderer);
    var policy = new ServerPolicy();
    policy.setVblBlocksMove(false);
    var player = mock(LocalPlayer.class);
    try (var mapTool = mockStatic(MapTool.class);
        var walker = walker(zone)) {
      mapTool.when(MapTool::getFrame).thenReturn(frame);
      mapTool.when(MapTool::getPlayer).thenReturn(player);
      mapTool.when(MapTool::getServerPolicy).thenReturn(policy);
      assertFalse(blocked(walker, DesktopPathInputs.forLeg(zone, true, Set.of(), null)));
      when(frame.getZoneRenderer(zone)).thenReturn(null);
      addMask(zone, Zone.TopologyType.MBL);
      assertTrue(blocked(walker, DesktopPathInputs.forLeg(zone, true, Set.of(), null)));
      when(frame.getZoneRenderer(zone)).thenReturn(renderer);
      assertTrue(blocked(walker, DesktopPathInputs.forLeg(zone, true, Set.of(), null)));
      verify(zone, times(2)).getMasks(Set.of(Zone.TopologyType.MBL), null);
    }
  }

  @Test
  void restrictedRequestWithoutSupplierRequiresCleanCompatibleTopology() {
    var zone = squareZone();
    var key = new Object();
    try (var walker = walker(zone)) {
      assertFalse(blocked(walker, inputs(key, MovementBlockingTopology::new)));
      assertFalse(blocked(walker, inputs(key, null)));
      assertTrue(blocked(walker, inputs(new Object(), null)));
      assertEquals(0.0, walker.getDistance());

      assertFalse(blocked(walker, inputs(key, MovementBlockingTopology::new)));
      addMask(zone, Zone.TopologyType.MBL);
      assertTrue(blocked(walker, inputs(key, null)));
      assertEquals(0.0, walker.getDistance());
      assertTrue(walker.getBlockedMoves().isEmpty());
      assertTrue(blocked(walker, inputs(key, () -> topology(zone))));
    }
  }

  @Test
  void equalKeysReuseButDistinctSourcesWithTheSameRevisionStayIsolated() {
    record Revision(Object source, int version) {}
    var zone = squareZone();
    var other = squareZone();
    addMask(other, Zone.TopologyType.MBL);
    var builds = new AtomicInteger();
    try (var walker = walker(zone)) {
      Supplier<MovementBlockingTopology> first =
          () -> {
            builds.incrementAndGet();
            return topology(zone);
          };
      assertFalse(blocked(walker, inputs(new Revision(zone, 1), first)));
      assertFalse(blocked(walker, inputs(new Revision(zone, 1), first)));
      assertEquals(1, builds.get());
      assertTrue(blocked(walker, inputs(new Revision(other, 1), () -> topology(other))));
      assertFalse(blocked(walker, inputs(new Revision(zone, 1), first)));
      assertEquals(2, builds.get());
    }
  }

  private static boolean blocked(AbstractAStarWalker walker, CalculationInputs input) {
    var start = new CellPoint(0, 0);
    var goal = new CellPoint(1, 0);
    assertEquals(List.of(start, goal), walker.calculatePath(start, goal, input));
    return goal.isAStarCanceled();
  }

  private static CalculationInputs inputs(Object key, Supplier<MovementBlockingTopology> supplier) {
    return new CalculationInputs(
        key, supplier, Optional.empty(), true, Set.of(), System.currentTimeMillis(), 10000, null);
  }

  private static void addMask(Zone zone, Zone.TopologyType type) {
    zone.updateMaskTopology(new Area(zone.getGrid().getBounds(new CellPoint(1, 0))), false, type);
  }

  private static MovementBlockingTopology topology(Zone zone) {
    return new MovementBlockingTopology(
        zone.getWalls(), zone.getMasks(Set.of(Zone.TopologyType.MBL), null));
  }

  private static Zone squareZone() {
    var zone = new Zone();
    var grid = new SquareGrid();
    grid.setSize(10);
    zone.setGrid(grid);
    zone.setUnitsPerCell(1);
    return zone;
  }

  private static AStarSquareEuclideanWalker walker(Zone zone) {
    return new AStarSquareEuclideanWalker(zone, WalkerMetric.NO_DIAGONALS);
  }
}
