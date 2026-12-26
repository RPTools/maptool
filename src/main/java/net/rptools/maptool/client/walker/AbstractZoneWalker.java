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
import java.util.List;
import java.util.ListIterator;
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
    partialPaths.clear();
    addWaypoints(inputs, points);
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
    PartialPath oldPartial = partialPaths.remove(partialPaths.size() - 1);

    partialPaths.add(
        new PartialPath(
            oldPartial.start, point, calculatePath(oldPartial.start, point, inputs.get())));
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
    if (aPoint == null || partialPaths == null || partialPaths.isEmpty()) {
      return false;
    }

    // Find the partial path with the given end point
    ListIterator<PartialPath> i = partialPaths.listIterator();
    while (i.hasNext()) {
      PartialPath path = i.next();
      if (path.end.equals(aPoint)) {
        // If this is the last partial path then done, otherwise
        // combine this path and the next and replace them with a combined path
        if (!i.hasNext()) {
          return false;
        }
        i.remove();
        PartialPath path2 = i.next();
        i.set(
            new PartialPath(
                path.start, path2.end, calculatePath(path.start, path2.end, inputs.get())));
        return true;
      } // endif
    } // endwhile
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
