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
package net.rptools.maptool.client.ui.zone.renderer;

import com.google.common.eventbus.Subscribe;
import java.awt.*;
import java.awt.geom.Rectangle2D;
import net.rptools.maptool.client.*;
import net.rptools.maptool.client.swing.ImageBorder;
import net.rptools.maptool.client.tool.drawing.ExposeTool;
import net.rptools.maptool.client.ui.theme.Borders;
import net.rptools.maptool.client.ui.theme.RessourceManager;
import net.rptools.maptool.client.ui.zone.ZoneView;
import net.rptools.maptool.client.ui.zone.ZoneViewModel;
import net.rptools.maptool.events.MapToolEventBus;
import net.rptools.maptool.model.*;
import net.rptools.maptool.model.zones.GridChanged;

public class SelectionRenderer {
  private final RenderHelper renderHelper;
  private final ZoneViewModel viewModel;
  private final ZoneView zoneView;
  private Grid grid;
  private Shape gridShape;
  private boolean alignToImage;
  private boolean drawlocation;

  public SelectionRenderer(RenderHelper renderHelper, ZoneViewModel viewModel, ZoneView zoneView) {
    this.renderHelper = renderHelper.withTimerPrefix("SelectionRenderer");
    this.viewModel = viewModel;
    this.grid = viewModel.zone.getGrid();
    this.gridShape = grid.getCellShape();
    this.zoneView = zoneView;
    this.alignToImage = AppPreferences.selectMarqueeAlignToImage.get();
    this.drawlocation = AppPreferences.selectMarqueeAlignToImageShowLocation.get();
    AppPreferences.selectMarqueeAlignToImage.onChange(b -> this.alignToImage = b);
    AppPreferences.selectMarqueeAlignToImageShowLocation.onChange(b -> this.drawlocation = b);
    MapToolEventBus.get().register(this);
  }

  public void drawSelectBorder(Graphics2D g, ZoneViewModel.TokenPosition position) {
    g = (Graphics2D) g.create();

    var token = position.token();
    var zoneScale = this.viewModel.getZoneScale();

    final ImageBorder selectedBorder;

    if (MapTool.getServerPolicy().isUseIndividualFOW()
        && token.getLayer().supportsVision()
        && zoneView.isUsingVision()
        && MapTool.getFrame().getToolbox().getSelectedTool() instanceof ExposeTool<?>) {
      selectedBorder = RessourceManager.getBorder(Borders.FOW_TOOLS);
    } else if (!AppUtil.playerOwns(token)) {
      selectedBorder = AppStyle.selectedUnownedBorder;
    } else if (viewModel.getHighlightCommonMacros().contains(token.getId())) {
      selectedBorder = AppStyle.commonMacroBorder;
    } else if (token.getLayer().isStampLayer()) {
      selectedBorder = AppStyle.selectedStampBorder;
    } else {
      selectedBorder = AppStyle.selectedBorder;
    }

    Rectangle2D footprint = zoneScale.toScreenSpace(position.footprintBounds());
    Rectangle2D selectionBounds;
    if (alignToImage) {
      selectionBounds = zoneScale.toScreenSpace(token.getImageBounds(viewModel.zone));
    } else {
      selectionBounds = footprint;
    }

    if (drawlocation && (token.getAnchorX() != 0 || token.getAnchorY() != 0)) {
      FootprintRenderer.paint(g, viewModel, position);
    }

    if (token.hasFacing() && token.getShape() == Token.TokenShape.TOP_DOWN) {
      // Rotated -- facing defaults to down, or -90  degrees
      g.rotate(
          Math.toRadians(token.getFacingInDegrees()),
          footprint.getCenterX(),
          footprint.getCenterY());
    }

    selectedBorder.paintAround(
        g,
        (int) selectionBounds.getMinX(),
        (int) selectionBounds.getMinY(),
        (int) selectionBounds.getWidth(),
        (int) selectionBounds.getHeight());
  }

  @Subscribe
  void onGridChanged(GridChanged gridChanged) {
    if (gridChanged.zone() != null) {
      this.grid = gridChanged.zone().getGrid();
      this.gridShape = this.grid.getCellShape();
    }
  }
}
