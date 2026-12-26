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

import java.awt.geom.Area;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.rptools.maptool.client.ui.zone.vbl.MovementBlockingTopology;
import net.rptools.maptool.model.Token.TerrainModifierOperation;

/**
 * Inputs for one leg. Topology revisions are compared by value and must identify the geometry
 * source and selection. A missing supplier can reuse only clean topology with an equal revision.
 * Without valid topology, restricted movement fails and unrestricted movement uses empty topology.
 * An empty fog optional is unrestricted; an empty Area exposes no cells.
 *
 * <p>Resolve policy and visibility before supplying these inputs. The topology supplier runs on a
 * cache miss and must read stable source geometry. The fog area must remain stable until copied.
 * Times use the {@link System#currentTimeMillis()} clock. Cancellation uses the calculating
 * thread's interrupt status.
 */
public record CalculationInputs(
    Object topologyRevision,
    @Nullable Supplier<MovementBlockingTopology> topology,
    Optional<Area> exposedArea,
    boolean restrictMovement,
    Set<TerrainModifierOperation> terrainModifiersIgnored,
    long startedAtMillis,
    long timeoutMillis,
    @Nullable Consumer<SearchNode> observer) {
  public CalculationInputs {
    Objects.requireNonNull(topologyRevision);
    Objects.requireNonNull(exposedArea);
    terrainModifiersIgnored = Set.copyOf(terrainModifiersIgnored);
    if (timeoutMillis < 0) {
      throw new IllegalArgumentException("The pathfinding timeout must be nonnegative");
    }
  }

  /** Immutable diagnostics for a candidate considered by the search. */
  public record SearchNode(Cell cell, double cost, double heuristic, @Nullable Cell parent) {}

  public record Cell(int x, int y, boolean oddDiagonal) {}
}
