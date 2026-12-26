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

import com.google.common.collect.Iterables;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.geom.Path2D;
import java.text.NumberFormat;
import java.util.List;
import java.util.Map;
import javafx.application.Platform;
import javafx.scene.ImageCursor;
import javax.swing.AbstractAction;
import javax.swing.Action;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import net.rptools.maptool.client.ScreenPoint;
import net.rptools.maptool.client.swing.SwingUtil;
import net.rptools.maptool.client.ui.theme.Images;
import net.rptools.maptool.client.ui.theme.RessourceManager;
import net.rptools.maptool.client.ui.zone.DesktopPathInputs;
import net.rptools.maptool.client.ui.zone.ZoneOverlay;
import net.rptools.maptool.client.ui.zone.renderer.ZoneRenderer;
import net.rptools.maptool.client.walker.ZoneWalker;
import net.rptools.maptool.model.CellPoint;
import net.rptools.maptool.model.Path;
import net.rptools.maptool.model.ZonePoint;
import net.rptools.maptool.util.GraphicsUtil;

/** */
public class MeasureTool extends DefaultTool implements ZoneOverlay {

  public static final String CURSOR_NAME = "Measure tool";

  private ZoneWalker walker;
  private Path<ZonePoint> gridlessPath;
  private ZonePoint currentGridlessPoint;

  private static Cursor measureCursor;
  private static javafx.scene.Cursor measureCursorFX;

  public MeasureTool() {
    measureCursor =
        Toolkit.getDefaultToolkit()
            .createCustomCursor(
                RessourceManager.getImage(Images.MEASURE), new Point(2, 28), CURSOR_NAME);
    Platform.runLater(
        () ->
            measureCursorFX = new ImageCursor(RessourceManager.getFxImage(Images.MEASURE), 2, 28));
  }

  public static Cursor getMeasureCursor() {
    return measureCursor;
  }

  public static javafx.scene.Cursor getMeasureCursorFX() {
    return measureCursorFX;
  }

  @Override
  protected void attachTo(ZoneRenderer renderer) {
    renderer.setCursor(measureCursor);
    super.attachTo(renderer);
  }

  @Override
  protected void detachFrom(ZoneRenderer renderer) {
    renderer.setCursor(Cursor.getDefaultCursor());
    super.detachFrom(renderer);
  }

  @Override
  public String getTooltip() {
    return "tool.measure.tooltip";
  }

  @Override
  public String getInstructions() {
    return "tool.measure.instructions";
  }

  public void paintOverlay(ZoneRenderer renderer, Graphics2D g) {
    var zone = renderer.getZone();

    if (walker != null) {
      renderer.renderPath(
          g, walker.getPath(), zone.getGrid().getType().getFootprints().getDefault());

      // distance label position to be below the last cell in the path and justified centrally
      Rectangle lastCellPointBounds = zone.getGrid().getBounds(walker.getLastPoint());
      ZonePoint zp =
          new ZonePoint(
              (int) lastCellPointBounds.getCenterX(), (int) lastCellPointBounds.getMaxY());
      ScreenPoint sp =
          ScreenPoint.fromZonePointRnd(renderer.getViewModel().getZoneScale(), zp.x, zp.y);

      GraphicsUtil.drawBoxedString(
          g, Double.toString(walker.getDistance()), (int) sp.x, (int) sp.y + 10);
    } else if (gridlessPath != null) {
      // distance
      double c = 0;
      var path2D = new Path2D.Double();
      ZonePoint lastZP = null;
      for (ZonePoint zp :
          Iterables.concat(gridlessPath.getCellPath(), List.of(currentGridlessPoint))) {
        var sp = renderer.getViewModel().getZoneScale().toScreenSpace(zp.x, zp.y);
        if (lastZP == null) {
          path2D.moveTo(sp.x, sp.y);
        } else {
          path2D.lineTo(sp.x, sp.y);
          double a = (double) lastZP.x - zp.x;
          double b = (double) lastZP.y - zp.y;
          c += Math.hypot(a, b);
        }
        lastZP = zp;
      }
      assert lastZP != null : "Our non-empty iterable was empty!";

      c /= zone.getGrid().getSize();
      c *= zone.getUnitsPerCell();

      Object oldAA = SwingUtil.useAntiAliasing(g);
      try {
        g.setColor(Color.black);
        g.draw(path2D);

        String distance = NumberFormat.getInstance().format(c);
        ScreenPoint sp = renderer.getViewModel().getZoneScale().toScreenSpace(lastZP.x, lastZP.y);

        // distance label position to be below measure tool cursor and left justified
        GraphicsUtil.drawBoxedString(g, distance, (int) sp.x, (int) sp.y + 20, SwingUtilities.LEFT);

      } finally {
        SwingUtil.restoreAntiAliasing(g, oldAA);
      }
    }
  }

  @Override
  protected void installKeystrokes(Map<KeyStroke, Action> actionMap) {
    super.installKeystrokes(actionMap);

    actionMap.put(
        KeyStroke.getKeyStroke(KeyEvent.VK_SPACE, 0, false),
        new AbstractAction() {
          public void actionPerformed(ActionEvent e) {
            // Waypoint
            if (walker != null) {
              CellPoint cp =
                  renderer
                      .getZone()
                      .getGrid()
                      .convert(
                          new ScreenPoint(mouseX, mouseY)
                              .convertToZone(renderer.getViewModel().getZoneScale()));
              walker.toggleWaypoint(() -> DesktopPathInputs.unrestricted(renderer.getZone()), cp);
            } else if (gridlessPath != null) {
              gridlessPath.appendWaypoint(currentGridlessPoint);
            }
          }
        });
  }

  ////
  // MOUSE LISTENER
  @Override
  public void mousePressed(java.awt.event.MouseEvent e) {
    ZoneRenderer renderer = (ZoneRenderer) e.getSource();

    if (SwingUtilities.isLeftMouseButton(e)) {
      if (renderer.getZone().getGrid().getCapabilities().isPathingSupported()) {
        CellPoint cellPoint = renderer.getCellAt(new ScreenPoint(e.getX(), e.getY()));
        walker = renderer.getZone().getGrid().createZoneWalker();
        walker.addWaypoints(
            () -> DesktopPathInputs.unrestricted(renderer.getZone()), cellPoint, cellPoint);
      } else {
        currentGridlessPoint =
            new ScreenPoint(e.getX(), e.getY())
                .convertToZone(renderer.getViewModel().getZoneScale());
        gridlessPath = new Path<>();
        gridlessPath.appendWaypoint(currentGridlessPoint);
      }
      renderer.repaint();
    } else {
      super.mousePressed(e);
    }
  }

  @Override
  public void mouseReleased(MouseEvent e) {
    super.mouseReleased(e);

    ZoneRenderer renderer = (ZoneRenderer) e.getSource();

    if (SwingUtilities.isLeftMouseButton(e)) {
      if (walker != null) {
        walker.close();
      }
      walker = null;
      gridlessPath = null;
      currentGridlessPoint = null;
      renderer.repaint();
    }
  }

  ////
  // MOUSE MOTION LISTENER
  @Override
  public void mouseDragged(MouseEvent e) {
    if (SwingUtilities.isRightMouseButton(e)) {
      super.mouseDragged(e);
    } else {
      ZoneRenderer renderer = (ZoneRenderer) e.getSource();
      if (walker != null && renderer.getZone().getGrid().getCapabilities().isPathingSupported()) {
        CellPoint cellPoint = renderer.getCellAt(new ScreenPoint(e.getX(), e.getY()));
        walker.replaceLastWaypoint(
            () -> DesktopPathInputs.unrestricted(renderer.getZone()), cellPoint);
      } else if (gridlessPath != null) {
        currentGridlessPoint =
            new ScreenPoint(e.getX(), e.getY())
                .convertToZone(renderer.getViewModel().getZoneScale());
      }
      renderer.repaint();
    }
  }
}
