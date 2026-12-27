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

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import javax.annotation.Nonnull;
import net.rptools.maptool.client.ui.zone.RenderPathWorker;
import net.rptools.maptool.model.CellPoint;
import net.rptools.maptool.model.Path;
import net.rptools.maptool.model.TokenFootprint;

/**
 * Stateful path calculation for a zone. Callers own the walker and must close it when it is no
 * longer needed.
 */
public interface ZoneWalker extends AutoCloseable {
  @Override
  void close();

  void setWaypoints(Supplier<CalculationInputs> inputs, CellPoint... points);

  void addWaypoints(Supplier<CalculationInputs> inputs, CellPoint... points);

  void replaceLastWaypoint(Supplier<CalculationInputs> inputs, CellPoint point);

  /** Removes the first matching explicit waypoint and joins its adjacent legs. */
  boolean removeWaypoint(Supplier<CalculationInputs> inputs, CellPoint point);

  /** Removes a matching explicit waypoint, or adds one at the supplied point. */
  boolean toggleWaypoint(Supplier<CalculationInputs> inputs, CellPoint point);

  /** Calculates one leg from the supplied context without editing the waypoints. */
  List<CellPoint> calculatePath(CellPoint start, CellPoint goal, CalculationInputs inputs);

  public boolean isWaypoint(CellPoint point);

  public double getDistance();

  public @Nonnull Path<CellPoint> getPath();

  public Path<CellPoint> getPath(RenderPathWorker renderPathWorker);

  public CellPoint getLastPoint();

  public void setFootprint(TokenFootprint footprint);

  public default Map<CellPoint, Set<CellPoint>> getBlockedMoves() {
    return null;
  }
}
