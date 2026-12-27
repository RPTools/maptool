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
package net.rptools.maptool.client.walker;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.function.Supplier;
import javax.annotation.Nonnull;
import net.rptools.maptool.client.ui.zone.RenderPathWorker;
import net.rptools.maptool.model.CellPoint;
import net.rptools.maptool.model.Path;
import net.rptools.maptool.model.Zone;

public abstract class AbstractZoneWalker implements ZoneWalker {

  protected final List<PartialPath> partialPaths = Collections.synchronizedList(new ArrayList<>());
  protected final Zone zone;
  protected RenderPathWorker renderPathWorker;

  public AbstractZoneWalker(Zone zone) {
    this.zone = zone;
  }

  public Zone getZone() {
    return zone;
  }

  public CellPoint getLastPoint() {
    synchronized (partialPaths) {
      if (partialPaths.isEmpty()) {
        return null;
      } else {
        return partialPaths.get(partialPaths.size() - 1).end;
      }
    }
  }

  @Override
  public void setWaypoints(Supplier<CalculationInputs> inputs, CellPoint... points) {
    var replacement = new ArrayList<PartialPath>();
    // A later leg can fail after an earlier leg has updated an existing waypoint's metadata.
    var originalEndpoints = new IdentityHashMap<CellPoint, CellPoint>();
    CellPoint previous = null;
    try {
      for (CellPoint current : points) {
        if (previous != null) {
          if (current != null) {
            originalEndpoints.computeIfAbsent(current, point -> (CellPoint) point.clone());
          }
          replacement.add(
              new PartialPath(previous, current, calculatePath(previous, current, inputs.get())));
        }
        previous = current;
      }
    } catch (RuntimeException | Error failure) {
      originalEndpoints.forEach(
          (point, original) -> {
            point.distanceTraveled = original.distanceTraveled;
            point.distanceTraveledWithoutTerrain = original.distanceTraveledWithoutTerrain;
            point.setAStarCanceled(original.isAStarCanceled());
          });
      throw failure;
    }
    synchronized (partialPaths) {
      partialPaths.clear();
      partialPaths.addAll(replacement);
    }
  }

  @Override
  public void addWaypoints(Supplier<CalculationInputs> inputs, CellPoint... points) {
    CellPoint previous =
        partialPaths.size() > 0 ? partialPaths.get(partialPaths.size() - 1).end : null;
    for (CellPoint current : points) {
      if (previous != null) {
        partialPaths.add(
            new PartialPath(previous, current, calculatePath(previous, current, inputs.get())));
      }
      previous = current;
    }
  }

  @Override
  public void replaceLastWaypoint(Supplier<CalculationInputs> inputs, CellPoint point) {
    if (partialPaths.isEmpty()) {
      return;
    }
    int last = partialPaths.size() - 1;
    CellPoint start = partialPaths.get(last).start;
    var replacement = new PartialPath(start, point, calculatePath(start, point, inputs.get()));
    partialPaths.set(last, replacement);
  }

  public Path<CellPoint> getPath(RenderPathWorker renderPathWorker) {
    this.renderPathWorker = renderPathWorker;
    return getPath();
  }

  public @Nonnull Path<CellPoint> getPath() {
    Path<CellPoint> path = new Path<>();

    synchronized (partialPaths) {
      if (!partialPaths.isEmpty()) {
        path.appendWaypoint(partialPaths.getFirst().start);

        for (PartialPath partial : partialPaths) {
          // First point is already in (end of a path = start of next path)
          if (!partial.path.isEmpty()) {
            path.appendPartialPath(partial.path.subList(1, partial.path.size()));
          }
        }
      }
    }

    return path;
  }

  public boolean isWaypoint(CellPoint point) {
    if (point == null) {
      return false;
    }

    PartialPath last = null;
    for (PartialPath partial : partialPaths) {
      if (partial.start.equals(point)) {
        return true;
      }

      last = partial;
    }
    if (last != null && last.end != null && last.end.equals(point)) {
      return true;
    }

    return false;
  }

  @Override
  public boolean removeWaypoint(Supplier<CalculationInputs> inputs, CellPoint aPoint) {
    if (aPoint == null) {
      return false;
    }

    for (int index = 0; index < partialPaths.size(); index++) {
      var first = partialPaths.get(index);
      if (!first.end.equals(aPoint)) {
        continue;
      }
      if (index + 1 == partialPaths.size()) {
        return false;
      }
      var second = partialPaths.get(index + 1);
      var joined =
          new PartialPath(
              first.start, second.end, calculatePath(first.start, second.end, inputs.get()));
      synchronized (partialPaths) {
        partialPaths.set(index, joined);
        partialPaths.remove(index + 1);
      }
      return true;
    }
    return false;
  }

  @Override
  public boolean toggleWaypoint(Supplier<CalculationInputs> inputs, CellPoint aPoint) {
    if (removeWaypoint(inputs, aPoint)) {
      return true;
    }
    addWaypoints(inputs, aPoint);
    return true;
  }

  /**
   * @see java.lang.Object#toString()
   */
  @Override
  public String toString() {
    StringBuilder s = new StringBuilder("Path: ");
    for (PartialPath path : partialPaths) {
      s.append("\n   ");
      s.append(path.toString());
    } // endfor
    return s.toString();
  }

  protected static class PartialPath {
    final CellPoint start;
    final CellPoint end;
    final List<CellPoint> path;

    public PartialPath(CellPoint start, CellPoint end, List<CellPoint> path) {
      this.start = start;
      this.end = end;
      this.path = path;

      // Get the distance traveled from the last partial path, eg from last waypoint...
      if (!path.isEmpty()) {
        this.end.distanceTraveled = path.get(path.size() - 1).distanceTraveled;
        this.end.distanceTraveledWithoutTerrain =
            path.get(path.size() - 1).distanceTraveledWithoutTerrain;
      }
    }

    /**
     * @see java.lang.Object#toString()
     */
    @Override
    public String toString() {
      StringBuilder s = new StringBuilder("PartialPath([");
      s.append(start.x);
      s.append(",");
      s.append(start.y);
      s.append("], [");
      s.append(end.x);
      s.append(",");
      s.append(end.y);
      s.append("]");
      return s.toString();
    }
  }
}
