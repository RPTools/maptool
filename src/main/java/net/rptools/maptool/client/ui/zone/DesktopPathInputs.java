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
package net.rptools.maptool.client.ui.zone;

import java.awt.Color;
import java.awt.EventQueue;
import java.awt.Rectangle;
import java.awt.geom.Area;
import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.rptools.maptool.client.DeveloperOptions;
import net.rptools.maptool.client.MapTool;
import net.rptools.maptool.client.ui.zone.vbl.MovementBlockingTopology;
import net.rptools.maptool.client.walker.CalculationInputs;
import net.rptools.maptool.client.walker.CalculationInputs.SearchNode;
import net.rptools.maptool.model.CellPoint;
import net.rptools.maptool.model.GUID;
import net.rptools.maptool.model.Label;
import net.rptools.maptool.model.Token.TerrainModifierOperation;
import net.rptools.maptool.model.Zone;

/**
 * Resolves desktop movement inputs on the caller's thread. For upstream desktop compatibility, an
 * empty exposed fog area is treated as unrestricted here; independent callers can still pass an
 * explicitly empty area to restrict movement to no exposed cells.
 */
public final class DesktopPathInputs {
  private record TopologyKey(Zone source, boolean vblBlocksMove, @Nullable GUID excludedToken) {}

  private static final List<GUID> debugLabels = new ArrayList<>();

  private DesktopPathInputs() {}

  public static CalculationInputs forLeg(
      Zone zone,
      boolean restrictMovement,
      Set<TerrainModifierOperation> exemptions,
      @Nullable GUID actingToken) {
    long started = System.currentTimeMillis();
    var renderer = MapTool.getFrame().getZoneRenderer(zone);
    var key = new TopologyKey(zone, MapTool.getServerPolicy().getVblBlocksMove(), actingToken);
    Supplier<MovementBlockingTopology> topology = null;
    Optional<Area> exposure = Optional.empty();
    // Movement geometry belongs to the zone. Only the fog perspective requires a renderer.
    if (renderer != null || restrictMovement) {
      var types =
          key.vblBlocksMove()
              ? EnumSet.allOf(Zone.TopologyType.class)
              : EnumSet.of(Zone.TopologyType.MBL);
      topology =
          () -> new MovementBlockingTopology(zone.getWalls(), zone.getMasks(types, actingToken));
    }
    if (renderer != null) {
      var view = renderer.getPlayerView();
      if (zone.hasFog() && !view.isGMView()) {
        var area = renderer.getZoneView().getVisibility(view).exposedArea();
        if (!area.isEmpty()) {
          exposure = Optional.of(area);
        }
      }
    }

    EventQueue.invokeLater(
        () -> {
          for (GUID labelId : debugLabels) {
            zone.removeLabel(labelId);
          }
          debugLabels.clear();
        });
    return new CalculationInputs(
        key,
        topology,
        exposure,
        restrictMovement,
        exemptions,
        started,
        MapTool.getPlayer().isGM() ? 5000 : 10000,
        DeveloperOptions.Toggle.ShowAiDebugging.get() ? node -> showDebugInfo(zone, node) : null);
  }

  public static CalculationInputs unrestricted(Zone zone) {
    return forLeg(zone, false, Set.of(), null);
  }

  private static void showDebugInfo(Zone zone, SearchNode node) {
    final int basis = zone.getGrid().getSize() / 10;
    final int xOffset = basis * (node.cell().oddDiagonal() ? 7 : 3);

    Rectangle cellBounds =
        zone.getGrid().getBounds(new CellPoint(node.cell().x(), node.cell().y()));
    DecimalFormat f = new DecimalFormat("##.00");

    Label gScore = new Label();
    Label hScore = new Label();
    Label fScore = new Label();
    Label parent = new Label();

    gScore.setLabel(f.format(node.cost()));
    gScore.setX(cellBounds.x + xOffset);
    gScore.setY(cellBounds.y + 1 * basis);

    hScore.setLabel(f.format(node.heuristic()));
    hScore.setX(cellBounds.x + xOffset);
    hScore.setY(cellBounds.y + 3 * basis);

    fScore.setLabel(f.format(node.cost() + node.heuristic()));
    fScore.setX(cellBounds.x + xOffset);
    fScore.setY(cellBounds.y + 5 * basis);
    fScore.setForegroundColor(Color.RED);

    if (node.parent() != null) {
      parent.setLabel(
          String.format(
              "(%d, %d | %s)",
              node.parent().x(), node.parent().y(), node.parent().oddDiagonal() ? "O" : "E"));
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
