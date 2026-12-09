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

import com.github.weisj.jsvg.util.ColorUtil;
import java.awt.*;
import java.awt.geom.*;
import java.util.*;
import java.util.List;
import net.rptools.lib.image.ImageUtil;
import net.rptools.maptool.client.AppPreferences;
import net.rptools.maptool.client.ui.Scale;
import net.rptools.maptool.client.ui.zone.ZoneViewModel;
import net.rptools.maptool.model.*;
import net.rptools.maptool.model.Grid.GridType;
import org.jspecify.annotations.NonNull;

public class FootprintRenderer {
  private static final double SHRINK = 0.94;
  private static final CellPoint ORIGIN = new CellPoint(0, 0);

  public static void paint(
      Graphics g, ZoneViewModel viewModel, ZoneViewModel.TokenPosition position) {
    final Graphics2D g2d = (Graphics2D) g.create();
    final Scale zoneScale = viewModel.getZoneScale();
    final Grid grid = viewModel.zone.getGrid();
    final Token token = position.token();
    final TokenFootprint footprint = token.getFootprint(grid);
    final Rectangle2D footprintBounds = zoneScale.toScreenSpace(position.footprintBounds());
    double cx = footprintBounds.getCenterX();
    double cy = footprintBounds.getCenterY();
    final boolean faceEdges = AppPreferences.faceEdge.get();
    final boolean faceVertices = AppPreferences.faceVertex.get();
    final Area fpArea = new Area();

    if (grid.getType().isIsometric()
        && token.getShape().equals(Token.TokenShape.TOP_DOWN)
        && token.hasFacing()) {
      // iso footprints rotate poorly so we build the representation separately
      fpArea.add(new Area(getGridCellShape(grid, footprint, token)));
    } else {
      // stack cells into area
      final Shape cellShape = getGridCellShape(grid, footprint, token);
      final List<CellPoint> cells = getFootprintCells(footprint);
      cells.forEach(
          cp -> {
            Point2D pt = grid.getCellCenter(cp);
            fpArea.add(
                new Area(
                    AffineTransform.getTranslateInstance(pt.getX(), pt.getY())
                        .createTransformedShape(cellShape)));
          });
    }
    // apply screen transform to area
    fpArea.transform(zoneScale.toScreenTransform());
    // align area to footprint
    fpArea.transform(
        AffineTransform.getTranslateInstance(
            cx - fpArea.getBounds2D().getCenterX(), cy - fpArea.getBounds2D().getCenterY()));
    // correct centre for lop-sided hex footprints
    if (grid.getType().isHex()
        && footprint.getName().equals("Large")
        && token.getShape().equals(Token.TokenShape.TOP_DOWN)
        && token.hasFacing()) {
      if (grid.getType() == GridType.HexHorizontal) {
        cy -= zoneScale.getScale() * grid.getCellHeight() / 8d;
      } else {
        cx -= zoneScale.getScale() * grid.getCellWidth() / 8d;
      }
    }
    // set up the strokes - one for contrasting background, one for the outline
    BasicStroke[] strokes =
        new BasicStroke[] {
          new BasicStroke((float) Math.clamp(3f * zoneScale.getScale(), 1.6, 8)),
          new BasicStroke((float) Math.clamp(2f * zoneScale.getScale(), 1, 6)),
        };
    Paint[] line = getLinePaint(grid);
    Paint fill = getFillPaint((Color) line[1], grid, footprintBounds);

    if (grid.getType().isNone()) {
      // gridless is different as it has no cells as such
      g2d.setStroke(strokes[0]);
      g2d.setPaint(line[0]);
      g2d.draw(fpArea);

      g2d.setPaint(fill);
      g2d.fill(fpArea);

      g2d.setStroke(strokes[1]);
      g2d.setPaint(line[1]);
      // create centre highlight shape
      final float diam = (float) (24 * zoneScale.getScale());
      g2d.draw(new Ellipse2D.Double(cx - diam / 2, cy - diam / 2, diam, diam));
    } else {
      if (token.getShape().equals(Token.TokenShape.TOP_DOWN) && token.hasFacing()) {
        // footprints are axially symmetrical only rotate unsnapped or vertex
        if (!token.isSnapToGrid() || faceVertices) {
          // align surface with token rotation
          int facing = token.getFacingInDegrees();
          if (faceEdges || faceVertices) {
            facing = grid.nearestFacing(facing, faceEdges, faceVertices);
          }
          g2d.rotate(Math.toRadians(facing), cx, cy);
        }
      }
      // contrast stroke
      g2d.setStroke(strokes[0]);
      g2d.setPaint(line[0]);
      g2d.draw(fpArea);
      // fill
      g2d.setPaint(fill);
      g2d.fill(fpArea);
      // outline
      g2d.setStroke(strokes[1]);
      g2d.setPaint(line[1]);
      g2d.draw(fpArea);
    }
    g2d.dispose();
  }

  /** derives the colours to use from the grid colour */
  private static Paint[] getLinePaint(Grid grid) {
    Zone zone = grid.getZone();
    int rgb = zone.getGridColor();
    Color c1 = ColorUtil.withAlpha(new Color(rgb), 1.f / 3.f);
    Color c2 = ColorUtil.withAlpha(new Color(ImageUtil.negativeColourInt(rgb)), 1.f / 3.f);
    if (GridType.None.equals(grid.getType())) {
      return new Paint[] {c2, c1};
    } else {
      return new Paint[] {c1, c2};
    }
  }

  /** based on grid type and line colour, create appropriate fill */
  private static Paint getFillPaint(Color line, Grid grid, Rectangle2D bounds) {
    if (!grid.getType().isNone()) {
      return ColorUtil.withAlpha(line, 1.f / 5.f);
    }
    Color fill =
        ColorUtil.withAlpha(new Color(ImageUtil.negativeColourInt(line.getRGB())), 1.f / 4.f);

    return new RadialGradientPaint(
        (float) bounds.getCenterX(),
        (float) bounds.getCenterY(),
        (float) bounds.getWidth() / 2,
        new float[] {0f, 1f},
        new Color[] {new Color(0f, 0f, 0f, 0f), fill});
  }

  private static List<CellPoint> getFootprintCells(TokenFootprint footprint) {
    return footprint.getOccupiedCells(ORIGIN).stream().toList();
  }

  /** Translates a Shape's location to its mid-point */
  private static Shape realignShape(Shape shape) {
    Rectangle2D bounds = shape.getBounds2D();
    if (bounds.getCenterX() == 0 && bounds.getCenterY() == 0) {
      return shape;
    } else {
      return AffineTransform.getTranslateInstance(-bounds.getCenterX(), -bounds.getCenterY())
          .createTransformedShape(shape);
    }
  }

  /** create a shape to draw sized for the zone scale and grid */
  private static Shape getGridCellShape(Grid grid, TokenFootprint footprint, Token token) {
    Shape shape;
    if (grid.getType().isNone()) {
      // use a circle so we have something to draw
      double diameter = grid.getSize() * footprint.getScale();
      shape = new Ellipse2D.Double(-diameter / 2, -diameter / 2, diameter, diameter);
    } else if (grid.getType().isIsometric()
        && token.getShape().equals(Token.TokenShape.TOP_DOWN)
        && token.hasFacing()) {
      // do weird stuff
      shape = createIsoShape(grid, footprint, token);
    } else {
      // get the shape
      shape = realignShape(grid.getCellShape());
      if (footprint.getScale() < 1) {
        // resize it for smaller tokens
        shape =
            AffineTransform.getScaleInstance(footprint.getScale(), footprint.getScale())
                .createTransformedShape(shape);
      } else {
        // make it a little smaller for a gap between cells
        shape = AffineTransform.getScaleInstance(SHRINK, SHRINK).createTransformedShape(shape);
      }
    }
    return shape;
  }

  /**
   * For single cells, build a rectangle inscribed within an ellipse based on the grid, otherwise a
   * scaled collection of cells
   */
  private static @NonNull Shape createIsoShape(Grid grid, TokenFootprint footprint, Token token) {
    List<CellPoint> cellPointSet = getFootprintCells(footprint);
    int facing = token.getFacingInDegrees();
    if (AppPreferences.faceEdge.get() || AppPreferences.faceVertex.get()) {
      facing =
          grid.nearestFacing(
              facing, AppPreferences.faceEdge.get(), AppPreferences.faceVertex.get());
    } else if (token.isSnapToGrid()) {
      facing = 0;
    }
    final double rotation = Math.toRadians(facing);
    double size = grid.getSize();

    if (cellPointSet.size() > 1) {
      List<Point2D.Double> points = cellPointSet.stream().map(grid::getCellCenter).toList();
      final Shape s =
          AffineTransform.getScaleInstance(SHRINK, SHRINK)
              .createTransformedShape(realignShape(grid.getCellShape()));
      final Area a = new Area();
      points.forEach(
          pt ->
              a.add(
                  new Area(
                      AffineTransform.getTranslateInstance(pt.getX(), pt.getY())
                          .createTransformedShape(s))));

      double width = a.getBounds2D().getWidth();
      double height = a.getBounds2D().getHeight();
      double scaleX = (width / 2 + width / 2 * Math.abs(Math.cos(rotation))) / width;
      double scaleY = (height + height * Math.abs(Math.sin(rotation))) / height;
      a.transform(AffineTransform.getScaleInstance(scaleX, scaleY));
      return a;
    } else {
      double fpScale = footprint.getScale();
      fpScale = fpScale == 1 ? SHRINK : fpScale;
      Path2D p = new Path2D.Double();
      size *= fpScale;
      // corner point on ellipse
      double x = size * Math.cos(rotation);
      double y = size / 2 * Math.sin(rotation);
      // adjacent corner, i.e. + 90
      double x_ = size * Math.cos(rotation + Math.PI / 2);
      double y_ = size / 2 * Math.sin(rotation + Math.PI / 2);

      p.moveTo(x, y);
      p.lineTo(x_, y_);
      p.lineTo(-x, -y);
      p.lineTo(-x_, -y_);
      p.closePath();

      return AffineTransform.getRotateInstance(-rotation).createTransformedShape(p);
    }
  }
}
