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
package net.rptools.maptool.client.tool.gridtool;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import javax.swing.JSpinner;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import net.rptools.maptool.client.MapTool;
import net.rptools.maptool.client.swing.AbeillePanel;
import net.rptools.maptool.client.ui.MapToolFrame;
import net.rptools.maptool.client.ui.zone.renderer.ZoneRenderer;
import net.rptools.maptool.model.Grid;
import net.rptools.maptool.model.HexGridHorizontal;
import net.rptools.maptool.model.HexGridVertical;
import net.rptools.maptool.model.Zone;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

public class GridToolTest {
  @Test
  void changingTheSizeInThePanelKeepsTheProportionsOfAVerticalHexGrid() throws Exception {
    assertProportionsKept(new HexGridVertical());
  }

  @Test
  void changingTheSizeInThePanelKeepsTheProportionsOfAHorizontalHexGrid() throws Exception {
    assertProportionsKept(new HexGridHorizontal());
  }

  private void assertProportionsKept(Grid grid) throws Exception {
    SwingUtilities.invokeAndWait(
        () -> {
          try (var mapTool = mockStatic(MapTool.class)) {
            var frame = mock(MapToolFrame.class);
            mapTool.when(MapTool::getFrame).thenReturn(frame);

            var zone = new Zone();
            zone.setGrid(grid);
            grid.setSize(100);
            var ratio = grid.getSecondDimension() / grid.getSize();

            var renderer = mock(ZoneRenderer.class);
            when(renderer.getZone()).thenReturn(zone);
            when(renderer.getActiveLayer()).thenReturn(Zone.Layer.TOKEN);

            new GridTool().attachTo(renderer);

            var panel = ArgumentCaptor.forClass(AbeillePanel.class);
            verify(frame).showControlPanel(panel.capture());
            var size = (JSpinner) panel.getValue().getComponent("gridSize");
            var secondDimension = (JTextField) panel.getValue().getComponent("gridSecondDimension");

            for (int newSize : new int[] {90, 80}) {
              size.setValue(newSize);

              assertEquals(newSize, grid.getSize());
              assertEquals(newSize * ratio, grid.getSecondDimension(), 0.01);
              assertEquals(newSize * ratio, Double.parseDouble(secondDimension.getText()), 0.01);
            }
          }
        });
  }
}
