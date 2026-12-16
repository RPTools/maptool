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
package net.rptools.maptool.util;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Transparency;
import java.awt.geom.AffineTransform;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import net.rptools.lib.image.ImageUtil;
import net.rptools.maptool.model.IsometricGrid;
import net.rptools.maptool.model.Token;
import net.rptools.maptool.model.Zone;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class TokenUtilTest {

  @Test
  @DisplayName("Test Guess Token Type")
  void testGuessTokenType() throws Exception {

    // SQUARE
    BufferedImage img = new BufferedImage(100, 100, Transparency.BITMASK);
    Graphics2D g = img.createGraphics();
    g.setColor(Color.blue);
    g.fillRect(0, 0, 100, 100);
    g.dispose();

    assertEquals(Token.TokenShape.SQUARE, TokenUtil.guessTokenType(img));

    img = ImageUtil.getCompatibleImage("net/rptools/maptool/client/image/squareToken.gif");

    assertEquals(Token.TokenShape.SQUARE, TokenUtil.guessTokenType(img));

    // CIRCLE
    img = new BufferedImage(100, 100, Transparency.BITMASK);
    g = img.createGraphics();
    g.setColor(Color.red);
    g.fillOval(0, 0, 100, 100);
    g.dispose();

    assertEquals(Token.TokenShape.CIRCLE, TokenUtil.guessTokenType(img));

    img = ImageUtil.getCompatibleImage("net/rptools/maptool/client/image/circleToken.png");

    assertEquals(Token.TokenShape.CIRCLE, TokenUtil.guessTokenType(img));

    // TOP DOWN
    img = new BufferedImage(100, 100, Transparency.BITMASK);
    g = img.createGraphics();
    g.setColor(Color.red);
    g.fillOval(0, 0, 10, 10);
    g.fillOval(90, 90, 10, 10);
    g.fillRect(0, 50, 100, 10);
    g.dispose();

    assertEquals(Token.TokenShape.TOP_DOWN, TokenUtil.guessTokenType(img));
  }

  @Test
  @DisplayName("Vertically flipped iso figure is mirrored in place on the base")
  void testIsoFlippedFigureVerticalFlipIsInPlace() {
    var zone = new Zone();
    zone.setGrid(new IsometricGrid());

    var token = new Token();
    token.setShape(Token.TokenShape.FIGURE);
    token.setIsFlippedIso(true);

    var imageSize = new Dimension(100, 100);
    var footprint = new Rectangle2D.Double(0, 0, 100, 50);

    var normal = TokenUtil.getRenderTransform(zone, token, imageSize, footprint);

    token.setFlippedY(true);
    var flippedY = TokenUtil.getRenderTransform(zone, token, imageSize, footprint);

    // A vertical flip of the token on the base is a mirror across the horizontal line through the
    // footprint centre, applied to the already-placed image.
    var mirror = new AffineTransform();
    mirror.translate(footprint.getCenterX(), footprint.getCenterY());
    mirror.scale(1, -1);
    mirror.translate(-footprint.getCenterX(), -footprint.getCenterY());
    mirror.concatenate(normal);

    double[] expected = new double[2];
    double[] actual = new double[2];
    for (double[] p : new double[][] {{0, 0}, {10, 80}, {100, 100}, {30, 20}}) {
      mirror.transform(p, 0, expected, 0, 1);
      flippedY.transform(p, 0, actual, 0, 1);
      assertEquals(expected[0], actual[0], 1e-6, "x mismatch");
      assertEquals(expected[1], actual[1], 1e-6, "y mismatch");
    }
  }

  @Test
  @DisplayName("Horizontally flipped iso figure mirrors the image before the iso transform")
  void testIsoFlippedFigureHorizontalFlipIsUnchanged() {
    var zone = new Zone();
    zone.setGrid(new IsometricGrid());

    var token = new Token();
    token.setShape(Token.TokenShape.FIGURE);
    token.setIsFlippedIso(true);

    var imageSize = new Dimension(100, 100);
    var footprint = new Rectangle2D.Double(0, 0, 100, 50);

    var normal = TokenUtil.getRenderTransform(zone, token, imageSize, footprint);

    token.setFlippedX(true);
    var flippedX = TokenUtil.getRenderTransform(zone, token, imageSize, footprint);

    // A horizontal flip mirrors the image pixels left to right, so the flipped image at image x
    // must match the normal image at image x mirrored across the image width.
    double[] expected = new double[2];
    double[] actual = new double[2];
    for (double[] p : new double[][] {{0, 0}, {10, 80}, {100, 100}, {30, 20}}) {
      normal.transform(new double[] {imageSize.getWidth() - p[0], p[1]}, 0, expected, 0, 1);
      flippedX.transform(p, 0, actual, 0, 1);
      assertEquals(expected[0], actual[0], 1e-6, "x mismatch");
      assertEquals(expected[1], actual[1], 1e-6, "y mismatch");
    }
  }
}
