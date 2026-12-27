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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.google.common.util.concurrent.MoreExecutors;
import java.awt.Rectangle;
import java.awt.event.MouseEvent;
import java.awt.geom.Area;
import java.util.List;
import java.util.Set;
import net.rptools.maptool.client.MapTool;
import net.rptools.maptool.client.tool.MeasureTool;
import net.rptools.maptool.client.ui.MapToolFrame;
import net.rptools.maptool.client.ui.zone.PlayerView;
import net.rptools.maptool.client.ui.zone.ZoneView;
import net.rptools.maptool.client.ui.zone.renderer.SelectionSet;
import net.rptools.maptool.client.ui.zone.renderer.ZoneRenderer;
import net.rptools.maptool.client.walker.WalkerMetric;
import net.rptools.maptool.model.CellPoint;
import net.rptools.maptool.model.SquareGrid;
import net.rptools.maptool.model.Token;
import net.rptools.maptool.model.Zone;
import net.rptools.maptool.model.player.LocalPlayer;
import net.rptools.maptool.server.ServerPolicy;
import org.junit.jupiter.api.Test;

class DesktopPathCallerTest {
  @Test
  void remotePreviewUsesTheLocalFogViewAndTheMovingTokensMaskExclusion() throws Exception {
    var zone = spy(squareZone());
    // The spy and its grid must use the same zone identity for renderer lookup and model events.
    zone.getGrid().setZone(zone);
    zone.setHasFog(true);
    var token = tokenAtOrigin(zone);
    token.setMaskTopology(Zone.TopologyType.MBL, new Area(new Rectangle(0, 0, 10, 10)));
    var renderer = mock(ZoneRenderer.class);
    setField(ZoneRenderer.class, renderer, "zone", zone);
    when(renderer.getZone()).thenReturn(zone);
    var frame = mock(MapToolFrame.class);
    when(frame.getZoneRenderer(zone)).thenReturn(renderer);
    var view = mock(PlayerView.class);
    var zoneView = mock(ZoneView.class);
    when(renderer.getZoneView()).thenReturn(zoneView);
    when(renderer.getPlayerView()).thenReturn(view);
    var exposed = new Area(zone.getGrid().getBounds(new CellPoint(0, 0)));
    when(zoneView.getVisibility(view))
        .thenReturn(new ZoneView.Visibility(new Area(), exposed, new Area(), new Area()));
    var policy = mock(ServerPolicy.class);
    when(policy.isUsingAstarPathfinding()).thenReturn(true);
    when(policy.getMovementMetric()).thenReturn(WalkerMetric.NO_DIAGONALS);

    try (var mapTool = mockStatic(MapTool.class);
        var executor = MoreExecutors.newDirectExecutorService()) {
      mapTool.when(MapTool::getFrame).thenReturn(frame);
      mapTool.when(MapTool::getPlayer).thenReturn(mock(LocalPlayer.class));
      mapTool.when(MapTool::getServerPolicy).thenReturn(policy);
      var selection =
          new SelectionSet(renderer, "remote player", token.getId(), Set.of(token.getId()));
      setField(SelectionSet.class, selection, "renderPathThreadPool", executor);
      try {
        var goal = new CellPoint(1, 0);
        selection.update(zone.getGrid().convert(goal));
        var last = selection.getWalker().getPath().getCellPath().getLast();
        assertEquals(goal, last);
        assertTrue(last.isAStarCanceled());
        verify(zone).getMasks(Set.of(Zone.TopologyType.MBL), token.getId());

        // Closing the local renderer removes its fog restriction from the preview.
        when(frame.getZoneRenderer(zone)).thenReturn(null);
        selection.update(zone.getGrid().convert(goal));
        var path = selection.getWalker().getPath().getCellPath();
        assertEquals(List.of(new CellPoint(0, 0), goal), path);
        assertFalse(path.getLast().isAStarCanceled());
        assertEquals(1.0, selection.getWalker().getDistance());
      } finally {
        selection.cancel();
      }
    }
  }

  @Test
  void snappedDragKeepsWaypointAndOneTwoOneCost() throws Exception {
    var zone = squareZone();
    var token = tokenAtOrigin(zone);
    var renderer = mock(ZoneRenderer.class);
    setField(ZoneRenderer.class, renderer, "zone", zone);
    when(renderer.getZone()).thenReturn(zone);
    var frame = mock(MapToolFrame.class);
    var policy = mock(ServerPolicy.class);
    var player = mock(LocalPlayer.class);
    when(policy.isUsingAstarPathfinding()).thenReturn(true);
    when(policy.getMovementMetric()).thenReturn(WalkerMetric.ONE_TWO_ONE);
    try (var mapTool = mockStatic(MapTool.class);
        var executor = MoreExecutors.newDirectExecutorService()) {
      mapTool.when(MapTool::getFrame).thenReturn(frame);
      mapTool.when(MapTool::getPlayer).thenReturn(player);
      mapTool.when(MapTool::getServerPolicy).thenReturn(policy);
      var selection =
          new SelectionSet(renderer, "local player", token.getId(), Set.of(token.getId()));
      setField(SelectionSet.class, selection, "renderPathThreadPool", executor);
      try {
        var start = new CellPoint(0, 0);
        var via = new CellPoint(1, 1);
        var goal = new CellPoint(2, 2);
        selection.update(zone.getGrid().convert(via));
        selection.toggleWaypoint(zone.getGrid().convert(via));
        selection.update(zone.getGrid().convert(goal));
        var route = selection.getWalker().getPath();
        assertEquals(List.of(start, via, goal), route.getWayPointList());
        assertEquals(List.of(start, via, goal), route.getCellPath());
        assertEquals(3.0, selection.getWalker().getDistance());
      } finally {
        selection.cancel();
      }
    }
  }

  @Test
  void measureMouseDragUsesUnrestrictedNativeSearch() throws Exception {
    var zone = squareZone();
    var grid = spy((SquareGrid) zone.getGrid());
    zone.setGrid(grid);
    var renderer = mock(ZoneRenderer.class);
    when(renderer.getZone()).thenReturn(zone);
    var start = new CellPoint(0, 0);
    var goal = new CellPoint(2, 0);
    when(renderer.getCellAt(any())).thenReturn(start, goal);
    var leftPress = mock(MouseEvent.class);
    when(leftPress.getSource()).thenReturn(renderer);
    when(leftPress.getButton()).thenReturn(MouseEvent.BUTTON1);
    var drag = mock(MouseEvent.class);
    when(drag.getSource()).thenReturn(renderer);
    var measure = mock(MeasureTool.class, CALLS_REAL_METHODS);

    try (var walker = new AStarSquareEuclideanWalker(zone, WalkerMetric.NO_DIAGONALS);
        var mapTool = mockStatic(MapTool.class)) {
      doReturn(walker).when(grid).createZoneWalker();
      mapTool.when(MapTool::getFrame).thenReturn(mock(MapToolFrame.class));
      mapTool.when(MapTool::getServerPolicy).thenReturn(mock(ServerPolicy.class));
      mapTool.when(MapTool::getPlayer).thenReturn(mock(LocalPlayer.class));
      measure.mousePressed(leftPress);
      measure.mouseDragged(drag);
      assertEquals(List.of(start, new CellPoint(1, 0), goal), walker.getPath().getCellPath());
      assertEquals(2.0, walker.getDistance());
    }
  }

  private static Zone squareZone() {
    var grid = new SquareGrid();
    grid.setSize(10);
    var zone = new Zone();
    zone.setGrid(grid);
    zone.setUnitsPerCell(1);
    return zone;
  }

  private static Token tokenAtOrigin(Zone zone) {
    var token = new Token();
    token.setSnapToGrid(true);
    token.setSnapToScale(true);
    token.setWidth(10);
    token.setHeight(10);
    zone.putToken(token);
    return token;
  }

  private static void setField(Class<?> declaringClass, Object target, String name, Object value)
      throws ReflectiveOperationException {
    var field = declaringClass.getDeclaredField(name);
    field.setAccessible(true);
    field.set(target, value);
  }
}
