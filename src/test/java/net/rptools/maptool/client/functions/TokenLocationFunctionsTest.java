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
package net.rptools.maptool.client.functions;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.awt.Point;
import java.util.Map;
import net.rptools.maptool.model.GUID;
import net.rptools.maptool.model.SquareGrid;
import net.rptools.maptool.model.Token;
import net.rptools.maptool.model.TokenFootprint;
import net.rptools.maptool.model.Zone;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class TokenLocationFunctionsTest {
  private Zone zone;
  private Token token;

  @BeforeEach
  void setUp() {
    zone = new Zone();
    zone.setGrid(new SquareGrid());
    token = new Token();
    token.setSnapToGrid(true);
    token.setSnapToScale(true);
    zone.putToken(token);

    // Pick the smallest footprint, i.e. a token smaller than medium.
    Map.Entry<GUID, TokenFootprint> smallest = null;
    for (var entry : zone.getGrid().getType().getFootprints()) {
      if (smallest == null || entry.getValue().getScale() < smallest.getValue().getScale()) {
        smallest = entry;
      }
    }
    GUID id = smallest.getKey();
    token.setFootprintId(zone.getGrid().getType(), id);
  }

  /** Mirrors what the moveToken macro function does to the token's position. */
  private void moveTokenTo(int x, int y) {
    Point offset = TokenLocationFunctions.getTokenPixelLocationOffset(zone, token);
    token.setX(x - offset.x);
    token.setY(y - offset.y);
  }

  @Test
  void repeatedMoveTokenToTheSameLocationIsStable() {
    moveTokenTo(0, 0);
    int expectedX = token.getX();
    int expectedY = token.getY();

    for (int i = 0; i < 20; i++) {
      moveTokenTo(0, 0);
      assertEquals(expectedX, token.getX(), "x drifted on call " + i);
      assertEquals(expectedY, token.getY(), "y drifted on call " + i);
    }
  }
}
