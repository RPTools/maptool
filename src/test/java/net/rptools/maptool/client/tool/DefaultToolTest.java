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
package net.rptools.maptool.client.tool;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Set;
import javax.swing.SwingUtilities;
import net.rptools.maptool.client.ui.zone.renderer.ZoneRenderer;
import net.rptools.maptool.model.SquareGrid;
import net.rptools.maptool.model.Token;
import net.rptools.maptool.model.Zone;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Switching tools must leave the token selection alone, switching layers clears it (#5990). */
class DefaultToolTest {
  private static class TestTool extends DefaultTool {
    @Override
    public String getTooltip() {
      return "tool.pointer.tooltip";
    }

    @Override
    public String getInstructions() {
      return "tool.pointer.instructions";
    }
  }

  private Token token;
  private ZoneRenderer renderer;

  @BeforeEach
  void setUp() throws Exception {
    SwingUtilities.invokeAndWait(
        () -> {
          token = new Token("token", null);
          token.setLayer(Zone.Layer.GM);
          var zone = new Zone();
          zone.setGrid(new SquareGrid());
          zone.putToken(token);

          renderer = new ZoneRenderer(zone);
          renderer.setActiveLayer(Zone.Layer.GM);
          renderer.getSelectionModel().replaceSelection(List.of(token.getId()));
        });
  }

  @Test
  void attachingToolKeepsTokenSelection() throws Exception {
    // A new tool starts out on the token layer, so it has to catch up with the renderer.
    SwingUtilities.invokeAndWait(() -> new TestTool().attachTo(renderer));

    assertEquals(Zone.Layer.GM, renderer.getActiveLayer());
    assertEquals(Set.of(token.getId()), renderer.getSelectionModel().getSelectedTokenIds());
  }

  @Test
  void pickingAnotherLayerClearsTokenSelection() throws Exception {
    SwingUtilities.invokeAndWait(
        () -> {
          var tool = new TestTool();
          tool.attachTo(renderer);
          renderer.getSelectionModel().replaceSelection(List.of(token.getId()));
          tool.getLayerSelectionDialog().setSelectedLayer(Zone.Layer.OBJECT);
        });

    assertEquals(Zone.Layer.OBJECT, renderer.getActiveLayer());
    assertEquals(Set.of(), renderer.getSelectionModel().getSelectedTokenIds());
  }
}
