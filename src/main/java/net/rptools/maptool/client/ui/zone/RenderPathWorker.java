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

import java.util.function.Supplier;
import javax.annotation.Nonnull;
import javax.swing.SwingWorker;
import net.rptools.maptool.client.ui.zone.renderer.ZoneRenderer;
import net.rptools.maptool.client.walker.CalculationInputs;
import net.rptools.maptool.client.walker.ZoneWalker;
import net.rptools.maptool.model.CellPoint;

public class RenderPathWorker extends SwingWorker<Void, Void> {

  private final ZoneRenderer zoneRenderer;
  private final ZoneWalker walker;
  private final CellPoint endPoint;
  private final Supplier<CalculationInputs> inputs;

  public RenderPathWorker(
      @Nonnull ZoneWalker walker,
      CellPoint endPoint,
      Supplier<CalculationInputs> inputs,
      ZoneRenderer zoneRenderer) {
    this.walker = walker;
    this.endPoint = endPoint;
    this.inputs = inputs;
    this.zoneRenderer = zoneRenderer;
  }

  @Override
  protected Void doInBackground() {
    walker.replaceLastWaypoint(inputs, endPoint);
    return null;
  }

  @Override
  protected void done() {
    zoneRenderer.repaint();
  }
}
