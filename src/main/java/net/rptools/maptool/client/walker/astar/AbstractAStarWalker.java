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

import com.google.common.eventbus.Subscribe;
import java.awt.Color;
import java.awt.EventQueue;
import java.awt.Rectangle;
import java.awt.geom.Area;
import java.awt.geom.Rectangle2D;
import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.PriorityQueue;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import net.rptools.lib.GeometryUtil;
import net.rptools.maptool.client.DeveloperOptions;
import net.rptools.maptool.client.MapTool;
import net.rptools.maptool.client.ui.zone.vbl.MovementBlockingTopology;
import net.rptools.maptool.client.walker.AbstractZoneWalker;
import net.rptools.maptool.events.MapToolEventBus;
import net.rptools.maptool.model.CellPoint;
import net.rptools.maptool.model.GUID;
import net.rptools.maptool.model.Label;
import net.rptools.maptool.model.Token;
import net.rptools.maptool.model.TokenFootprint;
import net.rptools.maptool.model.Zone;
import net.rptools.maptool.model.zones.MaskTopologyChanged;
import net.rptools.maptool.model.zones.WallTopologyChanged;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.locationtech.jts.algorithm.ConvexHull;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.Geometry;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.LineString;
import org.locationtech.jts.geom.prep.PreparedGeometry;
import org.locationtech.jts.geom.prep.PreparedGeometryFactory;

public abstract class AbstractAStarWalker extends AbstractZoneWalker {
  private record TerrainModifier(Token.TerrainModifierOperation operation, double value) {}

  private static boolean isInteger(double d) {
    return (int) d == d;
  }

  private static final Logger log = LogManager.getLogger(AbstractAStarWalker.class);
  private static final Object DESKTOP_TOPOLOGY = new Object();

  private final GeometryFactory geometryFactory = new GeometryFactory();
  protected int crossX = 0;
  protected int crossY = 0;
  private Area fowExposedArea = new Area();
  private boolean fogRestricted;
  private boolean explicitFog;
  private double cell_cost = zone.getUnitsPerCell();
  private double distance = -1;
  private final AtomicBoolean invalidatedTopology = new AtomicBoolean(true);
  private Object topologyRevision = DESKTOP_TOPOLOGY;
  private @Nonnull MovementBlockingTopology preparedTopology = new MovementBlockingTopology();
  private PreparedGeometry fowExposedAreaGeometry = null;
  private TokenFootprint footprint = new TokenFootprint();
  private Map<CellPoint, Map<CellPoint, Boolean>> vblBlockedMovesByGoal = new ConcurrentHashMap<>();
  private Map<CellPoint, Map<CellPoint, Boolean>> fowBlockedMovesByGoal = new ConcurrentHashMap<>();
  private final Map<CellPoint, List<TerrainModifier>> terrainCells = new HashMap<>();

  /**
   * The IDs of all debugging labels, so we can remove them again later. Only access this on the
   * Swing thread _or else_.
   */
  private static final List<GUID> debugLabels = new ArrayList<>();

  public AbstractAStarWalker(Zone zone) {
    super(zone);

    // Get tokens on map that may affect movement
    for (Token token : zone.getTokensWithTerrainModifiers()) {
      Set<CellPoint> cells = token.getOccupiedCells(zone.getGrid());
      for (CellPoint cell : cells) {
        terrainCells
            .computeIfAbsent(cell, ignored -> new ArrayList<>())
            .add(
                new TerrainModifier(
                    token.getTerrainModifierOperation(), token.getTerrainModifier()));
      }
    }

    new MapToolEventBus().getMainEventBus().register(this);
  }

  @Override
  public void close() {
    new MapToolEventBus().getMainEventBus().unregister(this);
  }

  private void onTopologyChanged() {
    // This event is not called on the walker thread, so needs synchronization.
    invalidatedTopology.set(true);
  }

  @Subscribe
  private void onTopologyChanged(WallTopologyChanged event) {
    if (event.zone() != zone) {
      return;
    }
    onTopologyChanged();
  }

  @Subscribe
  private void onTopologyChanged(MaskTopologyChanged event) {
    if (event.zone() != zone) {
      return;
    }
    onTopologyChanged();
  }

  /**
   * Returns the list of neighbor cells that are valid for being movement-checked. This is an array
   * of (x,y) offsets (see the constants in this class) named as compass points.
   *
   * <p>It should be possible to query the current (x,y) CellPoint passed in to determine which
   * directions are feasible to move into. But it would require information about visibility (which
   * token is moving, does it have sight, and so on). Currently that information is not available
   * here, but perhaps an option Token parameter could be specified to the constructor? Or maybe as
   * the tree was scanned, since I believe all Grids share a common ZoneWalker.
   *
   * @param x the x of the CellPoint
   * @param y the y of the CellPoint
   * @return the array of (x,y) for the neighbor cells
   */
  protected abstract int[][] getNeighborMap(int x, int y);

  protected abstract double hScore(AStarCellPoint p1, CellPoint p2);

  protected abstract double getDiagonalMultiplier(int[] neighborArray);

  public double getDistance() {
    if (distance < 0) {
      return 0;
    } else {
      return distance;
    }
  }

  public Map<CellPoint, Set<CellPoint>> getBlockedMoves() {
    final Map<CellPoint, Set<CellPoint>> result = new HashMap<>();
    for (var entry : vblBlockedMovesByGoal.entrySet()) {
      result.put(
          entry.getKey(),
          entry.getValue().entrySet().stream()
              .filter(Map.Entry::getValue)
              .map(Map.Entry::getKey)
              .collect(Collectors.toSet()));
    }
    for (var entry : fowBlockedMovesByGoal.entrySet()) {
      result.put(
          entry.getKey(),
          entry.getValue().entrySet().stream()
              .filter(Map.Entry::getValue)
              .map(Map.Entry::getKey)
              .collect(Collectors.toSet()));
    }
    return result;
  }

  @Override
  public void setFootprint(TokenFootprint footprint) {
    this.footprint = footprint;
  }

  /**
   * Information resolved by the caller for a restricted movement calculation.
   *
   * <p>Reuse the same revision object only while the topology source, movement policy, and acting
   * token are unchanged. Supply a new revision when any of them changes. The supplier is invoked
   * only on a cache miss or zone topology invalidation.
   *
   * <p>Use {@code Optional.empty()} to explicitly disable fog restrictions. A supplied empty area
   * exposes no cells. The area must be stable while it is copied at the start of the request. Both
   * times use milliseconds, with the start on the {@link System#currentTimeMillis()} clock.
   */
  record CalculationInputs(
      Object topologyRevision,
      Supplier<MovementBlockingTopology> topology,
      Optional<Area> exposedArea,
      Set<Token.TerrainModifierOperation> terrainModifiersIgnored,
      long startedAtMillis,
      long timeoutMillis,
      boolean desktopDebugEffects) {
    CalculationInputs {
      Objects.requireNonNull(topologyRevision);
      Objects.requireNonNull(topology);
      Objects.requireNonNull(exposedArea);
      terrainModifiersIgnored = Set.copyOf(terrainModifiersIgnored);
      if (timeoutMillis < 0) {
        throw new IllegalArgumentException("The pathfinding timeout must be nonnegative");
      }
    }
  }

  @Override
  protected List<CellPoint> calculatePath(CellPoint start, CellPoint goal) {
    return prepareAndSearch(
        start,
        goal,
        this::updateFromDesktop,
        System::currentTimeMillis,
        () -> MapTool.getPlayer().isGM() ? 5000 : 10000,
        true);
  }

  /**
   * Calculates a restricted path using caller-supplied information.
   *
   * <p>An unreachable, timed-out, or interrupted search returns a fallback list containing the
   * start and goal, sets the supplied goal's A* cancellation flag, and sets the walker distance to
   * zero. Check the final cell's cancellation flag before using the result as a route. The caller
   * owns both mutable endpoints and must keep them stable during the call. Use a fresh goal for
   * each request, since failure mutates it and the fallback list retains both supplied endpoints.
   *
   * <p>The caller owns the walker and must serialize calculations and changes to the native zone.
   * Reuse the same topology revision object only while the supplied topology, movement policy, and
   * acting token remain unchanged. Terrain modifiers and units per cell are captured when the
   * walker is constructed. Create a new walker when that information changes during the model's
   * lifetime.
   */
  List<CellPoint> calculatePath(CellPoint start, CellPoint goal, CalculationInputs inputs) {
    Objects.requireNonNull(inputs);
    var previousRestriction = restrictMovement;
    var previousExemptions = terrainModifiersIgnored;
    restrictMovement = true;
    terrainModifiersIgnored = inputs.terrainModifiersIgnored();
    try {
      return prepareAndSearch(
          start,
          goal,
          () -> {
            updateTopology(inputs.topologyRevision(), inputs.topology());
            updateFog(inputs.exposedArea().map(Area::new).orElse(null), true);
          },
          inputs::startedAtMillis,
          inputs::timeoutMillis,
          inputs.desktopDebugEffects());
    } finally {
      restrictMovement = previousRestriction;
      terrainModifiersIgnored = previousExemptions;
    }
  }

  private List<CellPoint> prepareAndSearch(
      CellPoint start,
      CellPoint goal,
      Runnable refresh,
      LongSupplier startedAtMillis,
      LongSupplier timeoutMillis,
      boolean desktopDebugEffects) {
    crossX = start.x - goal.x;
    crossY = start.y - goal.y;

    Queue<AStarCellPoint> openList =
        new PriorityQueue<>(Comparator.comparingDouble(AStarCellPoint::fCost));
    Map<AStarCellPoint, AStarCellPoint> openSet = new HashMap<>(); // For faster lookups
    Set<AStarCellPoint> closedSet = new HashSet<>();

    long timeOut = startedAtMillis.getAsLong();

    var startNode = new AStarCellPoint(start, !isInteger(start.distanceTraveledWithoutTerrain));
    openList.add(startNode);
    openSet.put(startNode, startNode);

    // State refresh counts toward the existing search timeout.
    refresh.run();

    if (desktopDebugEffects) {
      // Erase previous debug labels.
      EventQueue.invokeLater(
          () -> {
            for (GUID labelId : debugLabels) {
              zone.removeLabel(labelId);
            }
            debugLabels.clear();
          });
    }

    return searchPath(
        start,
        goal,
        timeOut,
        timeoutMillis.getAsLong(),
        openList,
        openSet,
        closedSet,
        desktopDebugEffects);
  }

  private List<CellPoint> searchPath(
      CellPoint start,
      CellPoint goal,
      long timeOut,
      double estimatedTimeoutNeeded,
      Queue<AStarCellPoint> openList,
      Map<AStarCellPoint, AStarCellPoint> openSet,
      Set<AStarCellPoint> closedSet,
      boolean desktopDebugEffects) {

    AStarCellPoint currentNode = null;

    Rectangle2D pathfindingBounds = this.getPathfindingBounds(start, goal);

    log.debug("Starting pathfinding");
    log.debug("Pathfinding bounds are {}", pathfindingBounds);
    while (!openList.isEmpty()) {
      log.debug("Open list has {} elements", openList.size());

      if (System.currentTimeMillis() > timeOut + estimatedTimeoutNeeded) {
        log.info("Timing out after " + estimatedTimeoutNeeded);
        break;
      }

      currentNode = openList.remove();
      log.debug("Current node is {}", currentNode.position);
      openSet.remove(currentNode);
      if (currentNode.position.equals(goal)) {
        log.debug("Achieved our goal at {}", goal);
        break;
      }

      for (AStarCellPoint currentNeighbor :
          getNeighbors(currentNode, closedSet, pathfindingBounds)) {
        currentNeighbor.h = hScore(currentNeighbor, goal);
        if (desktopDebugEffects) {
          showDebugInfo(currentNeighbor);
        }

        if (openSet.containsKey(currentNeighbor)) {
          // check if it is cheaper to get here the way that we just came, versus the previous path
          AStarCellPoint oldNode = openSet.get(currentNeighbor);
          if (currentNeighbor.g < oldNode.g) {
            // We're about to modify the node cost, so we have to reinsert the node.
            openList.remove(oldNode);

            oldNode.replaceG(currentNeighbor);
            oldNode.parent = currentNode;

            openList.add(oldNode);
          }
          continue;
        }

        openList.add(currentNeighbor);
        openSet.put(currentNeighbor, currentNeighbor);
        log.debug("Added neighbor to open set: {}", currentNeighbor.position);
      }

      closedSet.add(currentNode);
      currentNode = null;

      /*
        We now calculate paths off the main UI thread but only one at a time.
        If the token moves, we cancel the thread and restart so we're only calculating the most
        recent path request. Clearing the list effectively finishes this thread gracefully.
      */
      if (Thread.interrupted()) {
        log.debug("Pathfinding cancelled");
        openList.clear();
      }
    }

    if (currentNode == null) {
      log.debug("Failed pathfinding");
    } else {
      log.debug("Completed pathfinding at {}", goal);
    }

    List<CellPoint> returnedCellPointList = new LinkedList<>();
    while (currentNode != null) {
      returnedCellPointList.add(currentNode.position);
      currentNode = currentNode.parent;
    }

    // We don't need to "calculate" distance after the fact as it's already stored as the G cost...
    if (!returnedCellPointList.isEmpty()) {
      distance = returnedCellPointList.get(0).getDistanceTraveled(zone);
    } else { // if path finding was interrupted because of timeout
      distance = 0;
      goal.setAStarCanceled(true);

      returnedCellPointList.add(goal);
      returnedCellPointList.add(start);
    }

    Collections.reverse(returnedCellPointList);
    timeOut = (System.currentTimeMillis() - timeOut);
    if (timeOut > 500) {
      log.debug("Time to calculate A* path warning: " + timeOut + "ms");
    }

    return returnedCellPointList;
  }

  private void updateFromDesktop() {
    // The renderer can be absent when the map is not visible to players.
    final var zoneRenderer = MapTool.getFrame().getZoneRenderer(zone);
    Area exposedArea = new Area();
    if (zoneRenderer != null) {
      final var zoneView = zoneRenderer.getZoneView();
      updateTopology(
          DESKTOP_TOPOLOGY,
          () -> {
            var topologyTypes =
                MapTool.getServerPolicy().getVblBlocksMove()
                    ? EnumSet.allOf(Zone.TopologyType.class)
                    : EnumSet.of(Zone.TopologyType.MBL);
            return new MovementBlockingTopology(
                zone.getWalls(),
                zone.getMasks(topologyTypes, keyToken == null ? null : keyToken.getId()));
          });

      var view = zoneRenderer.getPlayerView();
      if (zone.hasFog() && !view.isGMView()) {
        exposedArea = zoneView.getVisibility(view).exposedArea();
      }
    } else if (topologyRevision != DESKTOP_TOPOLOGY) {
      // V1 normally retains its previous topology here. Never retain an explicit caller's topology.
      preparedTopology = new MovementBlockingTopology();
      vblBlockedMovesByGoal.clear();
      topologyRevision = DESKTOP_TOPOLOGY;
      invalidatedTopology.set(true);
    }

    // V1 historically treats an empty exposed area as no fog restriction.
    updateFog(exposedArea, false);
  }

  private void updateTopology(Object revision, Supplier<MovementBlockingTopology> topology) {
    boolean invalidated = invalidatedTopology.compareAndSet(true, false);
    if (invalidated || topologyRevision != revision) {
      vblBlockedMovesByGoal.clear();
      try {
        preparedTopology = Objects.requireNonNull(topology.get());
        topologyRevision = revision;
      } catch (RuntimeException e) {
        if (revision != DESKTOP_TOPOLOGY) {
          invalidatedTopology.set(true);
        }
        throw e;
      }
    }
  }

  private void updateFog(@Nullable Area exposedArea, boolean explicit) {
    var area = exposedArea == null ? new Area() : exposedArea;
    boolean restricted = exposedArea != null && (explicit || !area.isEmpty());
    // The desktop path historically compares Area references. Explicit callers provide snapshots.
    boolean sameArea =
        explicit ? area.equals(fowExposedArea) : Objects.equals(area, fowExposedArea);
    if (explicit == explicitFog && sameArea && (!explicit || restricted == fogRestricted)) {
      return;
    }

    if (!explicit) {
      if (explicitFog) {
        fowExposedAreaGeometry = null;
      }
      fowBlockedMovesByGoal.clear();
      fowExposedArea = area;
      fogRestricted = restricted;
      explicitFog = false;
    }
    if (!restricted) {
      fowExposedAreaGeometry = null;
    } else {
      try {
        var geometry = area.isEmpty() ? geometryFactory.createPolygon() : GeometryUtil.toJts(area);
        fowExposedAreaGeometry = PreparedGeometryFactory.prepare(geometry);
      } catch (Exception e) {
        if (explicit) {
          throw new IllegalArgumentException("Could not prepare the supplied exposed fog area", e);
        }
        log.info("FoW Geometry oh oh: ", e);
      }
    }
    if (explicit) {
      fowBlockedMovesByGoal.clear();
      fowExposedArea = area;
      fogRestricted = restricted;
      explicitFog = true;
    }
  }

  /**
   * Find a suitable bounding box in which A* can look for paths.
   *
   * <p>The bounding box will surround all of the following:
   *
   * <ul>
   *   <li>All MBL/VBL
   *   <li>All terrain modifiers
   *   <li>The start and goal cells
   * </ul>
   *
   * Additionally, some padding is provided around all this so that a token can navigate around the
   * outside if necessary.
   *
   * @param start
   * @param goal
   * @return A bounding box suitable for constraining the A* search space.
   */
  protected Rectangle2D getPathfindingBounds(CellPoint start, CellPoint goal) {
    // Bounding box must contain all VBL/MBL ...
    var vblEnvelope = preparedTopology.getEnvelope();

    Rectangle2D pathfindingBounds =
        new Rectangle2D.Double(
            vblEnvelope.getMinX(),
            vblEnvelope.getMinY(),
            vblEnvelope.getWidth(),
            vblEnvelope.getHeight());

    pathfindingBounds = pathfindingBounds.createUnion(fowExposedArea.getBounds());
    // ... and the footprints of all terrain tokens ...
    for (var cellPoint : terrainCells.keySet()) {
      pathfindingBounds = pathfindingBounds.createUnion(zone.getGrid().getBounds(cellPoint));
    }
    // ... and the original token position ...
    pathfindingBounds = pathfindingBounds.createUnion(zone.getGrid().getBounds(start));
    // ... and the target token position ...
    pathfindingBounds = pathfindingBounds.createUnion(zone.getGrid().getBounds(goal));
    // ... and have ample room for the token to go anywhere around the outside if necessary.
    var tokenBounds = footprint.getBounds(zone.getGrid());
    // Expand by twice the token size to ensure plenty of room.
    pathfindingBounds.setRect(
        pathfindingBounds.getMinX() - 2 * tokenBounds.width,
        pathfindingBounds.getMinY() - 2 * tokenBounds.height,
        pathfindingBounds.getWidth() + 4 * tokenBounds.width,
        pathfindingBounds.getHeight() + 4 * tokenBounds.height);

    return pathfindingBounds;
  }

  protected List<AStarCellPoint> getNeighbors(
      AStarCellPoint node, Set<AStarCellPoint> closedSet, Rectangle2D pathfindingBounds) {
    List<AStarCellPoint> neighbors = new ArrayList<>();
    int[][] neighborMap = getNeighborMap(node.position.x, node.position.y);

    // Find all the neighbors.
    for (int[] neighborArray : neighborMap) {
      double terrainMultiplier = 0;
      double terrainAdder = 0;
      boolean terrainIsFree = false;
      boolean blockNode = false;

      // Get diagonal cost multiplier, if any...
      double diagonalMultiplier = getDiagonalMultiplier(neighborArray);
      boolean invertEvenOddDiagonals = !isInteger(diagonalMultiplier);

      AStarCellPoint neighbor =
          new AStarCellPoint(
              node.position.x + neighborArray[0],
              node.position.y + neighborArray[1],
              node.isOddStepOfOneTwoOneMovement ^ invertEvenOddDiagonals);
      log.debug("Checking neighbor: {}", neighbor.position);
      if (closedSet.contains(neighbor)) {
        log.debug("Rejected neighbor for being in the closed set: {}", neighbor.position);
        continue;
      }

      if (!zone.getGrid().getBounds(node.position).intersects(pathfindingBounds)) {
        log.debug("Rejected neighbor for being out of bounds: {}", neighbor.position);
        // This position is too far out to possibly be part of the optimal path.
        closedSet.add(neighbor);
        continue;
      }

      // Add the cell we're coming from
      neighbor.parent = node;

      // Don't count VBL or Terrain Modifiers
      if (restrictMovement) {
        if (tokenFootprintIntersectsVBL(neighbor.position)) {
          // The token would overlap VBL if moved to this position, so it is not a valid position.
          closedSet.add(neighbor);
          log.debug("Rejected neighbor for being inside MBL: {}", neighbor.position);
          continue;
        }

        Set<CellPoint> occupiedCells =
            footprint.getOccupiedCells(
                node.position, zone.getGrid().getType().getOffsetTranslator());
        for (CellPoint cellPoint : occupiedCells) {
          // Check whether moving the occupied cell to its new location would be prohibited by VBL.
          var cellNeighbor =
              new CellPoint(cellPoint.x + neighborArray[0], cellPoint.y + neighborArray[1]);
          if (vblBlocksMovement(cellPoint, cellNeighbor)) {
            blockNode = true;
            log.debug("MBL blocked movement to neighbor: {}", neighbor.position);
            break;
          }
          if (fowBlocksMovement(cellPoint, cellNeighbor)) {
            log.debug("FOW blocked movement to neighbor to {}", neighbor.position);
            blockNode = true;
            break;
          }
        }

        if (blockNode) {
          continue;
        }

        // Check for terrain modifiers
        for (TerrainModifier terrainModifier :
            terrainCells.getOrDefault(neighbor.position, Collections.emptyList())) {
          if (!terrainModifiersIgnored.contains(terrainModifier.operation)) {
            switch (terrainModifier.operation) {
              case MULTIPLY:
                terrainMultiplier += terrainModifier.value;
                break;
              case ADD:
                terrainAdder += terrainModifier.value;
                break;
              case BLOCK:
                // Terrain blocking applies equally regardless of even/odd diagonals.
                closedSet.add(new AStarCellPoint(neighbor.position, false));
                closedSet.add(new AStarCellPoint(neighbor.position, true));
                blockNode = true;
                continue;
              case FREE:
                terrainIsFree = true;
                break;
              case NONE:
                break;
            }
          }
        }
      }
      terrainAdder = terrainAdder / cell_cost;

      if (blockNode) {
        log.debug("Terrain blocked movement to neighbor to {}", neighbor.position);
        continue;
      }

      // If the total terrainMultiplier equals out to zero, or there were no multipliers,
      // set to 1 so we do math right...
      if (terrainMultiplier == 0) {
        terrainMultiplier = 1;
      }

      terrainMultiplier = Math.abs(terrainMultiplier); // net negative multipliers screw with the AI

      if (terrainIsFree) {
        neighbor.g = node.g;
        neighbor.position.distanceTraveled = node.position.distanceTraveled;
      } else {
        neighbor.position.distanceTraveledWithoutTerrain =
            node.position.distanceTraveledWithoutTerrain + diagonalMultiplier;

        if (neighbor.isOddStepOfOneTwoOneMovement()) {
          neighbor.g = node.g + terrainAdder + terrainMultiplier;

          neighbor.position.distanceTraveled =
              node.position.distanceTraveled + terrainAdder + terrainMultiplier;
        } else {
          neighbor.g = node.g + terrainAdder + terrainMultiplier * Math.ceil(diagonalMultiplier);

          neighbor.position.distanceTraveled =
              node.position.distanceTraveled
                  + terrainAdder
                  + terrainMultiplier * Math.ceil(diagonalMultiplier);
        }
      }

      log.debug("Accepted neighbor: {}", neighbor.position);
      neighbors.add(neighbor);
    }

    return neighbors;
  }

  private boolean tokenFootprintIntersectsVBL(CellPoint position) {
    var points =
        footprint
            .getOccupiedCells(position, zone.getGrid().getType().getOffsetTranslator())
            .stream()
            .map(
                cellPoint -> {
                  var bounds = zone.getGrid().getBounds(cellPoint);
                  return new Coordinate(bounds.getCenterX(), bounds.getCenterY());
                })
            .toArray(Coordinate[]::new);
    Geometry footprintGeometry = new ConvexHull(points, geometryFactory).getConvexHull();

    return preparedTopology.intersects(footprintGeometry);
  }

  private boolean vblBlocksMovement(CellPoint start, CellPoint goal) {
    Map<CellPoint, Boolean> blockedMoves =
        vblBlockedMovesByGoal.computeIfAbsent(goal, pos -> new HashMap<>());
    Boolean test = blockedMoves.get(start);
    // if it's null then the test for that direction hasn't been set yet otherwise just return the
    // previous result
    if (test != null) {
      return test;
    }

    Rectangle startBounds = zone.getGrid().getBounds(start);
    Rectangle goalBounds = zone.getGrid().getBounds(goal);

    if (goalBounds.isEmpty() || startBounds.isEmpty()) {
      return false;
    }

    // NEW WAY - use polygon test
    double x1 = startBounds.getCenterX();
    double y1 = startBounds.getCenterY();
    double x2 = goalBounds.getCenterX();
    double y2 = goalBounds.getCenterY();
    LineString centerRay =
        geometryFactory.createLineString(
            new Coordinate[] {new Coordinate(x1, y1), new Coordinate(x2, y2)});

    boolean blocksMovement;
    try {
      blocksMovement = preparedTopology.intersects(centerRay);
    } catch (Exception e) {
      log.info("clipped.intersects oh oh: ", e);
      return true;
    }

    blockedMoves.put(start, blocksMovement);

    return blocksMovement;
  }

  private boolean fowBlocksMovement(CellPoint start, CellPoint goal) {
    if (fowExposedAreaGeometry == null) {
      return false;
    }

    Map<CellPoint, Boolean> blockedMoves =
        fowBlockedMovesByGoal.computeIfAbsent(goal, pos -> new HashMap<>());
    Boolean test = blockedMoves.get(start);
    // if it's null then the test for that direction hasn't been set yet otherwise just return the
    // previous result
    if (test != null) {
      return test;
    }

    Rectangle startBounds = zone.getGrid().getBounds(start);
    Rectangle goalBounds = zone.getGrid().getBounds(goal);

    if (goalBounds.isEmpty() || startBounds.isEmpty()) {
      return false;
    }

    // Check whether a center-to-center line touches hard FoW.
    double x1 = startBounds.getCenterX();
    double y1 = startBounds.getCenterY();
    double x2 = goalBounds.getCenterX();
    double y2 = goalBounds.getCenterY();
    LineString centerRay =
        geometryFactory.createLineString(
            new Coordinate[] {new Coordinate(x1, y1), new Coordinate(x2, y2)});

    boolean blocksMovement;
    try {
      blocksMovement = !fowExposedAreaGeometry.covers(centerRay);
    } catch (Exception e) {
      log.info("clipped.intersects oh oh: ", e);
      return true;
    }

    blockedMoves.put(start, blocksMovement);

    return blocksMovement;
  }

  protected void showDebugInfo(AStarCellPoint node) {
    if (!DeveloperOptions.Toggle.ShowAiDebugging.get()) {
      return;
    }

    final int basis = zone.getGrid().getSize() / 10;
    final int xOffset = basis * (node.isOddStepOfOneTwoOneMovement ? 7 : 3);

    Rectangle cellBounds = zone.getGrid().getBounds(node.position);
    DecimalFormat f = new DecimalFormat("##.00");

    Label gScore = new Label();
    Label hScore = new Label();
    Label fScore = new Label();
    Label parent = new Label();

    gScore.setLabel(f.format(node.g));
    gScore.setX(cellBounds.x + xOffset);
    gScore.setY(cellBounds.y + 1 * basis);

    hScore.setLabel(f.format(node.h));
    hScore.setX(cellBounds.x + xOffset);
    hScore.setY(cellBounds.y + 3 * basis);

    fScore.setLabel(f.format(node.fCost()));
    fScore.setX(cellBounds.x + xOffset);
    fScore.setY(cellBounds.y + 5 * basis);
    fScore.setForegroundColor(Color.RED);

    if (node.parent != null) {
      parent.setLabel(
          String.format(
              "(%d, %d | %s)",
              node.parent.position.x,
              node.parent.position.y,
              node.parent.isOddStepOfOneTwoOneMovement() ? "O" : "E"));
    } else {
      parent.setLabel("(none)");
    }
    parent.setX(cellBounds.x + xOffset);
    parent.setY(cellBounds.y + 7 * basis);
    parent.setForegroundColor(Color.BLUE);

    EventQueue.invokeLater(
        () -> {
          // Track labels to delete later
          debugLabels.addAll(
              List.of(gScore.getId(), hScore.getId(), fScore.getId(), parent.getId()));
          zone.putLabel(gScore);
          zone.putLabel(hScore);
          zone.putLabel(fScore);
          zone.putLabel(parent);
        });
  }
}
