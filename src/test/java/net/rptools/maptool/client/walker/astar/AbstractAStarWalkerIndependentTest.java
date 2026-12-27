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
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.awt.Point;
import java.awt.Rectangle;
import java.awt.geom.Area;
import java.awt.geom.Point2D;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.rptools.lib.GeometryUtil;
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
import net.rptools.maptool.model.Grid;
import net.rptools.maptool.model.HexGridVertical;
import net.rptools.maptool.model.SquareGrid;
import net.rptools.maptool.model.Token;
import net.rptools.maptool.model.Token.TerrainModifierOperation;
import net.rptools.maptool.model.TokenFootprint;
import net.rptools.maptool.model.Zone;
import net.rptools.maptool.model.Zone.TopologyType;
import net.rptools.maptool.model.player.LocalPlayer;
import net.rptools.maptool.model.topology.WallTopology;
import net.rptools.maptool.server.ServerPolicy;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class AbstractAStarWalkerIndependentTest {
  @Test
  void routesAroundWallAndRebuildsOnlyForARevisionOrZoneInvalidation() {
    var zone = zone(new SquareGrid());
    var walls = detourWall(zone);
    var revision = new Object();
    var builds = new AtomicInteger();
    var start = new CellPoint(0, 0);
    var goal = new CellPoint(1, 0);

    try (var walker = squareWalker(zone)) {
      Supplier<MovementBlockingTopology> blockedTopology =
          () -> {
            builds.incrementAndGet();
            return new MovementBlockingTopology(walls, List.of());
          };
      for (int i = 0; i < 2; i++) {
        var path = calculate(walker, start, goal, revision, blockedTopology, Optional.empty());
        assertDetour(zone, walker, path);
      }
      assertEquals(1, builds.get());

      zone.replaceWalls(walls);
      assertDetour(
          zone,
          walker,
          calculate(walker, start, goal, revision, blockedTopology, Optional.empty()));
      assertEquals(2, builds.get());

      var path =
          calculate(
              walker,
              start,
              goal,
              new Object(),
              () -> {
                builds.incrementAndGet();
                return new MovementBlockingTopology();
              },
              Optional.empty());
      assertPath(zone, walker, path, List.of(start, goal), List.of(0.0, 1.0));
      assertEquals(3, builds.get());
    }
  }

  @Test
  void closedWallsMakeDestinationUnreachable() {
    var zone = zone(new SquareGrid());
    var start = new CellPoint(0, 0);
    var goal = new CellPoint(1, 0);
    var cell = zone.getGrid().getBounds(start);
    var topLeft = point(cell.getMinX() + 1, cell.getMinY() + 1);
    var walls = new WallTopology();
    walls.string(
        topLeft,
        wall -> {
          wall.push(point(cell.getMaxX() - 1, cell.getMinY() + 1));
          wall.push(point(cell.getMaxX() - 1, cell.getMaxY() - 1));
          wall.push(point(cell.getMinX() + 1, cell.getMaxY() - 1));
          wall.push(topLeft);
        });

    try (var walker = squareWalker(zone)) {
      var path =
          calculate(
              walker,
              start,
              goal,
              new Object(),
              () -> new MovementBlockingTopology(walls, List.of()),
              Optional.empty());
      assertUnreachable(zone, walker, path, start, goal);
    }
  }

  @Test
  void tokenMaskBlocksTheDestinationUnlessTheCallerExcludesThatToken() {
    var zone = zone(new SquareGrid());
    var start = new CellPoint(0, 0);
    var goal = new CellPoint(1, 0);
    var blocker = tokenAt(zone, goal);
    var size = zone.getGrid().getSize();
    blocker.setMaskTopology(TopologyType.MBL, new Area(new Rectangle(0, 0, size, size)));

    try (var walker = squareWalker(zone)) {
      var blocked =
          calculate(
              walker,
              start,
              goal,
              new Object(),
              () ->
                  new MovementBlockingTopology(
                      zone.getWalls(), zone.getMasks(Set.of(TopologyType.MBL), null)),
              Optional.empty());
      assertUnreachable(zone, walker, blocked, start, goal);

      var freshGoal = new CellPoint(1, 0);
      var excluded =
          calculate(
              walker,
              start,
              freshGoal,
              new Object(),
              () ->
                  new MovementBlockingTopology(
                      zone.getWalls(), zone.getMasks(Set.of(TopologyType.MBL), blocker.getId())),
              Optional.empty());
      assertPath(zone, walker, excluded, List.of(start, freshGoal), List.of(0.0, 1.0));
    }
  }

  @Test
  void exposedFogRestrictsTheRouteAndAccountsForTheWholeFootprint() {
    var zone = zone(new SquareGrid());
    var start = new CellPoint(0, 0);
    var hiddenGoal = new CellPoint(2, 0);
    var visibleGoal = new CellPoint(1, 0);
    var exposed =
        new Area(zone.getGrid().getBounds(start).union(zone.getGrid().getBounds(visibleGoal)));
    var revision = new Object();
    try (var walker = squareWalker(zone)) {
      var hidden =
          calculate(
              walker,
              start,
              hiddenGoal,
              revision,
              MovementBlockingTopology::new,
              Optional.of(exposed));
      assertUnreachable(zone, walker, hidden, start, hiddenGoal);

      var openGoal = new CellPoint(2, 0);
      var open =
          calculate(
              walker, start, openGoal, revision, MovementBlockingTopology::new, Optional.empty());
      assertPath(zone, walker, open, List.of(start, visibleGoal, openGoal), List.of(0.0, 1.0, 2.0));

      var visible =
          calculate(
              walker,
              start,
              visibleGoal,
              revision,
              MovementBlockingTopology::new,
              Optional.of(exposed));
      assertPath(zone, walker, visible, List.of(start, visibleGoal), List.of(0.0, 1.0));

      walker.setFootprint(new TokenFootprint("two rows", null, 1.0, List.of(new Point(0, 1))));
      var wideGoal = new CellPoint(1, 0);
      var wide =
          calculate(
              walker,
              start,
              wideGoal,
              revision,
              MovementBlockingTopology::new,
              Optional.of(exposed));
      assertUnreachable(zone, walker, wide, start, wideGoal);
    }
  }

  @Test
  void emptyDesktopFogExposureIsUnrestrictedButExplicitEmptyExposureIsNot() {
    var zone = zone(new SquareGrid());
    zone.setHasFog(true);
    var start = new CellPoint(0, 0);
    var goal = new CellPoint(1, 0);
    var frame = mock(MapToolFrame.class);
    var renderer = mock(ZoneRenderer.class);
    var view = mock(PlayerView.class);
    var zoneView = mock(ZoneView.class);
    when(frame.getZoneRenderer(zone)).thenReturn(renderer);
    when(renderer.getPlayerView()).thenReturn(view);
    when(renderer.getZoneView()).thenReturn(zoneView);
    when(view.isGMView()).thenReturn(false);
    when(zoneView.getVisibility(view))
        .thenReturn(new ZoneView.Visibility(new Area(), new Area(), new Area(), new Area()));

    try (var mapTool = mockStatic(MapTool.class);
        var walker = squareWalker(zone)) {
      mapTool.when(MapTool::getFrame).thenReturn(frame);
      mapTool.when(MapTool::getPlayer).thenReturn(mock(LocalPlayer.class));
      mapTool.when(MapTool::getServerPolicy).thenReturn(mock(ServerPolicy.class));

      var desktopInputs = DesktopPathInputs.forLeg(zone, true, Set.of(), null);
      assertTrue(desktopInputs.exposedArea().isEmpty());
      var desktopPath = walker.calculatePath(start, goal, desktopInputs);
      assertPath(zone, walker, desktopPath, List.of(start, goal), List.of(0.0, 1.0));

      var explicitlyEmptyPath =
          calculate(
              walker,
              start,
              goal,
              new Object(),
              MovementBlockingTopology::new,
              Optional.of(new Area()));
      assertUnreachable(zone, walker, explicitlyEmptyPath, start, goal);
    }
  }

  @Test
  void equivalentDesktopAndExplicitInputsProduceTheSameWallDetour() {
    var zone = zone(new SquareGrid());
    zone.replaceWalls(detourWall(zone));
    zone.setHasFog(true);
    var exposed = new Area(new Rectangle(-50, -50, 100, 100));

    try (var desktop = squareWalker(zone);
        var independent = squareWalker(zone)) {
      var explicit =
          calculate(
              independent,
              new CellPoint(0, 0),
              new CellPoint(1, 0),
              new Object(),
              () -> new MovementBlockingTopology(zone.getWalls(), List.of()),
              Optional.of(exposed));
      assertDetour(zone, independent, explicit);

      var legacy = desktopPath(zone, desktop, exposed, Set.of(TerrainModifierOperation.NONE));
      assertDetour(zone, desktop, legacy);
      assertEquals(explicit, legacy);
      assertEquals(costs(zone, explicit), costs(zone, legacy));
      assertEquals(independent.getDistance(), desktop.getDistance());
    }
  }

  @Test
  void desktopAndExplicitCalculationsDoNotReuseIncompatibleGeometryOnTheSameWalker() {
    var zone = zone(new SquareGrid());
    zone.setHasFog(true);
    var start = new CellPoint(0, 0);
    var goal = new CellPoint(1, 0);
    var startOnly = new Area(zone.getGrid().getBounds(start));
    var walls = detourWall(zone);
    var revision = new Object();
    var builds = new AtomicInteger();
    Supplier<MovementBlockingTopology> explicitTopology =
        () -> {
          builds.incrementAndGet();
          return new MovementBlockingTopology(walls, List.of());
        };

    try (var walker = squareWalker(zone)) {
      assertDetour(
          zone,
          walker,
          calculate(walker, start, goal, revision, explicitTopology, Optional.empty()));
      assertUnreachable(
          zone,
          walker,
          calculate(
              walker,
              start,
              new CellPoint(1, 0),
              revision,
              explicitTopology,
              Optional.of(startOnly)),
          start,
          goal);
      assertEquals(1, builds.get());

      // Without a renderer, the desktop path must drop both explicit restrictions.
      var frame = mock(MapToolFrame.class);
      var player = mock(LocalPlayer.class);
      try (var mapTool = mockStatic(MapTool.class)) {
        mapTool.when(MapTool::getFrame).thenReturn(frame);
        mapTool.when(MapTool::getServerPolicy).thenReturn(mock(ServerPolicy.class));
        mapTool.when(MapTool::getPlayer).thenReturn(player);
        walker.setWaypoints(
            () -> DesktopPathInputs.unrestricted(walker.getZone()),
            new CellPoint(0, 0),
            new CellPoint(0, 0));
        walker.replaceLastWaypoint(
            () -> DesktopPathInputs.forLeg(zone, true, Set.of(TerrainModifierOperation.NONE), null),
            new CellPoint(1, 0));
        assertPath(
            zone, walker, walker.getPath().getCellPath(), List.of(start, goal), List.of(0.0, 1.0));
      }

      // A renderer supplies its own fog restriction, with no movement-blocking walls.
      var desktop = desktopPath(zone, walker, startOnly, Set.of(TerrainModifierOperation.NONE));
      assertUnreachable(zone, walker, desktop, start, goal);

      // Returning to explicit mode rebuilds its topology and drops the desktop fog.
      assertDetour(
          zone,
          walker,
          calculate(
              walker, start, new CellPoint(1, 0), revision, explicitTopology, Optional.empty()));
      assertEquals(2, builds.get());
    }
  }

  @Test
  void addExemptionMatchesDesktopWithoutRebuildingTopology() {
    var zone = zone(new SquareGrid());
    var start = new CellPoint(0, 0);
    var goal = new CellPoint(1, 0);
    var terrain = tokenAt(zone, goal);
    terrain.setTerrainModifierOperation(TerrainModifierOperation.ADD);
    terrain.setTerrainModifier(1);

    var revision = new Object();
    var builds = new AtomicInteger();
    Supplier<MovementBlockingTopology> topology =
        () -> {
          builds.incrementAndGet();
          return new MovementBlockingTopology();
        };
    var exemptions = EnumSet.of(TerrainModifierOperation.ADD);

    try (var desktop = squareWalker(zone);
        var independent = squareWalker(zone)) {
      var normal = calculate(independent, start, goal, revision, topology, Optional.empty());
      assertPath(zone, independent, normal, List.of(start, goal), List.of(0.0, 2.0));

      var fullTerrain =
          desktopPath(zone, desktop, new Area(), Set.of(TerrainModifierOperation.NONE));
      assertPath(zone, desktop, fullTerrain, List.of(start, goal), List.of(0.0, 2.0));

      var input = inputs(revision, topology, Optional.empty(), exemptions);
      exemptions.clear();
      var exempt = independent.calculatePath(start, goal, input);
      assertPath(zone, independent, exempt, List.of(start, goal), List.of(0.0, 1.0));

      var desktopExempt =
          desktopPath(zone, desktop, new Area(), Set.of(TerrainModifierOperation.ADD));
      assertPath(zone, desktop, desktopExempt, List.of(start, goal), List.of(0.0, 1.0));

      var normalAgain = calculate(independent, start, goal, revision, topology, Optional.empty());
      assertPath(zone, independent, normalAgain, List.of(start, goal), List.of(0.0, 2.0));
      assertEquals(1, builds.get());
    }
  }

  @Test
  void blockExemptionMakesTerrainDestinationReachable() {
    var zone = zone(new SquareGrid());
    var start = new CellPoint(0, 0);
    var goal = new CellPoint(1, 0);
    var terrain = tokenAt(zone, goal);
    terrain.setTerrainModifierOperation(TerrainModifierOperation.BLOCK);
    var revision = new Object();

    try (var walker = squareWalker(zone)) {
      var blocked =
          calculate(walker, start, goal, revision, MovementBlockingTopology::new, Optional.empty());
      assertUnreachable(zone, walker, blocked, start, goal);

      var freshGoal = new CellPoint(1, 0);
      var exempt =
          walker.calculatePath(
              start,
              freshGoal,
              inputs(
                  revision,
                  MovementBlockingTopology::new,
                  Optional.empty(),
                  Set.of(TerrainModifierOperation.BLOCK)));
      assertPath(zone, walker, exempt, List.of(start, freshGoal), List.of(0.0, 1.0));
    }
  }

  @Test
  void explicitCalculationCanBeReusedAfterFailureAndCancellation() {
    var zone = zone(new SquareGrid());
    var start = new CellPoint(0, 0);
    var failure = new IllegalStateException("test topology failure");
    try (var walker = squareWalker(zone)) {
      var failureInputs =
          inputs(
              new Object(),
              () -> {
                throw failure;
              },
              Optional.empty(),
              Set.of(TerrainModifierOperation.ADD));
      assertSame(
          failure,
          assertThrows(
              IllegalStateException.class,
              () -> walker.calculatePath(start, new CellPoint(1, 0), failureInputs)));

      var goal = new CellPoint(1, 0);
      var expired =
          new CalculationInputs(
              new Object(),
              MovementBlockingTopology::new,
              Optional.empty(),
              true,
              Set.of(TerrainModifierOperation.BLOCK),
              System.currentTimeMillis() - 10000,
              5000,
              null);
      walker.calculatePath(start, goal, expired);
      assertTrue(goal.isAStarCanceled());
      var freshGoal = new CellPoint(1, 0);
      var path =
          calculate(
              walker,
              start,
              freshGoal,
              new Object(),
              MovementBlockingTopology::new,
              Optional.empty());
      assertPath(zone, walker, path, List.of(start, freshGoal), List.of(0.0, 1.0));
    }
  }

  @Test
  void explicitCalculationUsesTheNativeVerticalHexNeighbors() {
    var zone = zone(new HexGridVertical());
    var start = new CellPoint(0, 0);
    var goal = new CellPoint(1, -1);
    try (var walker = new AStarVertHexEuclideanWalker(zone)) {
      var path =
          calculate(
              walker, start, goal, new Object(), MovementBlockingTopology::new, Optional.empty());
      assertPath(zone, walker, path, List.of(start, goal), List.of(0.0, 1.0));
    }
  }

  @Test
  void interruptionDuringActiveSearchCancelsMovementAndWalkerCanBeReused() throws Exception {
    var zone = zone(new SquareGrid());
    var start = new CellPoint(0, 0);
    var goal = new CellPoint(1, 0);
    var terrain = tokenAt(zone, goal);
    terrain.setTerrainModifierOperation(TerrainModifierOperation.ADD);
    terrain.setTerrainModifier(1);
    var revision = new Object();
    var addExemption = Set.of(TerrainModifierOperation.ADD);

    try (var walker = squareWalker(zone)) {
      var searching = new CountDownLatch(1);
      var releaseObserver = new CountDownLatch(1);
      var calculation =
          new FutureTask<>(
              () -> {
                var result =
                    walker.calculatePath(
                        start,
                        goal,
                        new CalculationInputs(
                            revision,
                            MovementBlockingTopology::new,
                            Optional.empty(),
                            true,
                            addExemption,
                            System.currentTimeMillis(),
                            60_000,
                            node -> {
                              if (searching.getCount() == 0) {
                                return;
                              }
                              searching.countDown();
                              try {
                                releaseObserver.await(10, TimeUnit.SECONDS);
                                throw new AssertionError("Worker did not receive the interrupt");
                              } catch (InterruptedException interrupted) {
                                // Await clears the flag. Restore it so the native search handles
                                // cancellation.
                                Thread.currentThread().interrupt();
                              }
                            }));
                assertFalse(
                    Thread.currentThread().isInterrupted(), "Search should consume the interrupt");
                return result;
              });
      var worker = new Thread(calculation, "astar-interruption-test");
      worker.setDaemon(true);
      worker.start();
      try {
        assertTrue(searching.await(5, TimeUnit.SECONDS), "Worker never entered the search");
        worker.interrupt();
        assertUnreachable(zone, walker, calculation.get(5, TimeUnit.SECONDS), start, goal);
      } finally {
        releaseObserver.countDown();
        worker.interrupt();
        worker.join(10_000);
        assertFalse(worker.isAlive(), "Path calculation worker did not exit");
      }

      var freshGoal = new CellPoint(1, 0);
      var terrainApplies =
          calculate(
              walker, start, freshGoal, revision, MovementBlockingTopology::new, Optional.empty());
      assertPath(zone, walker, terrainApplies, List.of(start, freshGoal), List.of(0.0, 2.0));

      var startOnly = Optional.of(new Area(zone.getGrid().getBounds(start)));
      var unrestrictedGoal = new CellPoint(1, 0);
      var unrestricted =
          walker.calculatePath(
              start,
              unrestrictedGoal,
              new CalculationInputs(
                  revision,
                  MovementBlockingTopology::new,
                  startOnly,
                  false,
                  Set.of(),
                  System.currentTimeMillis(),
                  10_000,
                  null));
      assertPath(zone, walker, unrestricted, List.of(start, unrestrictedGoal), List.of(0.0, 1.0));

      var restrictedGoal = new CellPoint(1, 0);
      var restricted =
          calculate(
              walker, start, restrictedGoal, revision, MovementBlockingTopology::new, startOnly);
      assertUnreachable(zone, walker, restricted, start, restrictedGoal);
    }
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void replacementPreservesRouteWhenFogConversionThrows(boolean multipleLegs) {
    try (var walker = squareWalker(zone(new SquareGrid()))) {
      var revision = new Object();
      Supplier<CalculationInputs> normal =
          () -> inputs(revision, MovementBlockingTopology::new, Optional.empty(), Set.of());
      var start = new CellPoint(0, 0);
      var middle = new CellPoint(2, 0);
      var end = new CellPoint(4, 0);
      walker.setWaypoints(
          normal,
          multipleLegs ? new CellPoint[] {start, middle, end} : new CellPoint[] {start, end});
      var replacement = new CellPoint(6, 0);
      assertFogFailurePreservesRoute(
          walker, revision, failing -> walker.replaceLastWaypoint(failing, replacement));

      walker.replaceLastWaypoint(normal, replacement);
      assertEquals(replacement, walker.getLastPoint());
      assertEquals(
          multipleLegs ? List.of(start, middle, replacement) : List.of(start, replacement),
          walker.getPath().getWayPointList());
      assertEquals(6, walker.getDistance());
    }
  }

  @Test
  void setWaypointsPreservesRouteWhenLaterFogConversionThrows() {
    try (var walker = squareWalker(zone(new SquareGrid()))) {
      var revision = new Object();
      Supplier<CalculationInputs> normal =
          () -> inputs(revision, MovementBlockingTopology::new, Optional.empty(), Set.of());
      var end = new CellPoint(4, 0);
      walker.setWaypoints(normal, new CellPoint(0, 0), end);
      var legs = new AtomicInteger();
      assertFogFailurePreservesRoute(
          walker,
          revision,
          failing ->
              walker.setWaypoints(
                  () -> legs.getAndIncrement() == 0 ? normal.get() : failing.get(),
                  new CellPoint(3, 0),
                  end,
                  new CellPoint(5, 0)));

      walker.setWaypoints(normal, new CellPoint(0, 0), new CellPoint(6, 0));
      assertEquals(new CellPoint(6, 0), walker.getLastPoint());
      assertEquals(6, walker.getDistance());
    }
  }

  @Test
  void removingWaypointPreservesRouteWhenFogConversionThrows() {
    try (var walker = squareWalker(zone(new SquareGrid()))) {
      var revision = new Object();
      Supplier<CalculationInputs> normal =
          () -> inputs(revision, MovementBlockingTopology::new, Optional.empty(), Set.of());
      var start = new CellPoint(0, 0);
      var middle = new CellPoint(2, 0);
      var end = new CellPoint(4, 0);
      walker.setWaypoints(normal, start, middle, end);
      assertFogFailurePreservesRoute(
          walker, revision, failing -> walker.removeWaypoint(failing, middle));

      assertTrue(walker.removeWaypoint(normal, middle));
      assertEquals(List.of(start, end), walker.getPath().getWayPointList());
      assertEquals(4, walker.getDistance());
    }
  }

  @Test
  void replacementStillPublishesCancellationResult() {
    try (var walker = squareWalker(zone(new SquareGrid()))) {
      var revision = new Object();
      var start = new CellPoint(0, 0);
      walker.setWaypoints(
          () -> inputs(revision, MovementBlockingTopology::new, Optional.empty(), Set.of()),
          start,
          new CellPoint(2, 0));
      var replacement = new CellPoint(4, 0);
      walker.replaceLastWaypoint(
          () ->
              new CalculationInputs(
                  revision,
                  MovementBlockingTopology::new,
                  Optional.empty(),
                  true,
                  Set.of(),
                  0,
                  0,
                  null),
          replacement);
      assertEquals(List.of(start, replacement), walker.getPath().getCellPath());
      assertSame(replacement, walker.getLastPoint());
      assertTrue(replacement.isAStarCanceled());
      assertEquals(0, walker.getDistance());
    }
  }

  private static void assertFogFailurePreservesRoute(
      AbstractAStarWalker walker, Object revision, Consumer<Supplier<CalculationInputs>> edit) {
    var before = walker.getPath();
    var last = walker.getLastPoint();
    var distance = walker.getDistance();
    var lastDistance = last.distanceTraveled;
    var lastDistanceWithoutTerrain = last.distanceTraveledWithoutTerrain;
    var failure = new IllegalArgumentException("test fog conversion failure");
    try (var geometry = mockStatic(GeometryUtil.class, CALLS_REAL_METHODS)) {
      geometry.when(() -> GeometryUtil.toJts(any(Area.class))).thenThrow(failure);
      assertSame(
          failure,
          assertThrows(
              IllegalArgumentException.class,
              () ->
                  edit.accept(
                      () ->
                          inputs(
                              revision,
                              MovementBlockingTopology::new,
                              Optional.of(new Area(new Rectangle(0, 0, 100, 100))),
                              Set.of()))));
    }
    assertEquals(before.getCellPath(), walker.getPath().getCellPath());
    assertEquals(before.getWayPointList(), walker.getPath().getWayPointList());
    assertSame(last, walker.getLastPoint());
    assertEquals(distance, walker.getDistance());
    assertEquals(lastDistance, last.distanceTraveled);
    assertEquals(lastDistanceWithoutTerrain, last.distanceTraveledWithoutTerrain);
  }

  private static List<CellPoint> calculate(
      AbstractAStarWalker walker,
      CellPoint start,
      CellPoint goal,
      Object revision,
      Supplier<MovementBlockingTopology> topology,
      Optional<Area> exposed) {
    return walker.calculatePath(start, goal, inputs(revision, topology, exposed, Set.of()));
  }

  private static CalculationInputs inputs(
      Object revision,
      Supplier<MovementBlockingTopology> topology,
      Optional<Area> exposed,
      Set<TerrainModifierOperation> exemptions) {
    return new CalculationInputs(
        revision, topology, exposed, true, exemptions, System.currentTimeMillis(), 10000, null);
  }

  private static List<CellPoint> desktopPath(
      Zone zone,
      AbstractAStarWalker walker,
      Area exposed,
      Set<TerrainModifierOperation> exemptions) {
    var frame = mock(MapToolFrame.class);
    var renderer = mock(ZoneRenderer.class);
    var view = mock(PlayerView.class);
    var zoneView = mock(ZoneView.class);
    var policy = mock(ServerPolicy.class);
    var player = mock(LocalPlayer.class);
    when(frame.getZoneRenderer(zone)).thenReturn(renderer);
    when(renderer.getZoneView()).thenReturn(zoneView);
    when(renderer.getPlayerView()).thenReturn(view);
    when(zoneView.getVisibility(view))
        .thenReturn(new ZoneView.Visibility(new Area(), exposed, new Area(), new Area()));
    try (var mapTool = mockStatic(MapTool.class)) {
      mapTool.when(MapTool::getFrame).thenReturn(frame);
      mapTool.when(MapTool::getPlayer).thenReturn(player);
      mapTool.when(MapTool::getServerPolicy).thenReturn(policy);
      walker.setWaypoints(
          () -> DesktopPathInputs.unrestricted(walker.getZone()),
          new CellPoint(0, 0),
          new CellPoint(0, 0));
      walker.replaceLastWaypoint(
          () -> DesktopPathInputs.forLeg(zone, true, exemptions, null), new CellPoint(1, 0));
      return walker.getPath().getCellPath();
    }
  }

  private static void assertDetour(Zone zone, AbstractAStarWalker walker, List<CellPoint> path) {
    assertPath(
        zone,
        walker,
        path,
        List.of(new CellPoint(0, 0), new CellPoint(0, 1), new CellPoint(1, 1), new CellPoint(1, 0)),
        List.of(0.0, 1.0, 2.0, 3.0));
  }

  private static void assertPath(
      Zone zone,
      AbstractAStarWalker walker,
      List<CellPoint> path,
      List<CellPoint> expectedCells,
      List<Double> expectedCosts) {
    assertEquals(expectedCells, path);
    assertEquals(expectedCosts, costs(zone, path));
    assertEquals(expectedCosts.getLast(), walker.getDistance());
    assertFalse(path.getLast().isAStarCanceled());
  }

  private static void assertUnreachable(
      Zone zone,
      AbstractAStarWalker walker,
      List<CellPoint> path,
      CellPoint start,
      CellPoint goal) {
    assertEquals(List.of(start, goal), path);
    assertEquals(List.of(0.0, 0.0), costs(zone, path));
    assertEquals(0.0, walker.getDistance());
    assertTrue(path.getLast().isAStarCanceled());
  }

  private static List<Double> costs(Zone zone, List<CellPoint> path) {
    return path.stream().map(cell -> cell.getDistanceTraveled(zone)).toList();
  }

  private static WallTopology detourWall(Zone zone) {
    var cell = zone.getGrid().getBounds(new CellPoint(0, 0));
    var walls = new WallTopology();
    walls.string(
        point(cell.getMaxX(), cell.getMinY() - 100),
        wall -> wall.push(point(cell.getMaxX(), cell.getMaxY())));
    return walls;
  }

  private static Point2D point(double x, double y) {
    return new Point2D.Double(x, y);
  }

  private static Token tokenAt(Zone zone, CellPoint cell) {
    var token = new Token();
    var bounds = zone.getGrid().getBounds(cell);
    token.setX(bounds.x);
    token.setY(bounds.y);
    token.setWidth(bounds.width);
    token.setHeight(bounds.height);
    token.setSnapToGrid(true);
    token.setSnapToScale(true);
    zone.putToken(token);
    return token;
  }

  private static Zone zone(Grid grid) {
    grid.setSize(10);
    var zone = new Zone();
    zone.setGrid(grid);
    zone.setUnitsPerCell(1);
    return zone;
  }

  private static AStarSquareEuclideanWalker squareWalker(Zone zone) {
    return new AStarSquareEuclideanWalker(zone, WalkerMetric.NO_DIAGONALS);
  }
}
