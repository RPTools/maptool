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

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.awt.Rectangle;
import java.awt.geom.Area;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Set;
import net.rptools.maptool.model.GUID;
import net.rptools.maptool.model.Token;
import net.rptools.maptool.model.Zone;
import org.junit.jupiter.api.Test;

/** Markers drive the hover notes; the one on the top-most layer must be found first (#5964). */
class ZoneViewModelMarkerTest {
  private static final Rectangle BOUNDS = new Rectangle(0, 0, 50, 50);

  private static Token token(String name) {
    var token = new Token(name, null);
    token.setNotes(name + " notes");
    return token;
  }

  /** Finds the marker the way {@link ZoneViewModel#getMarkerAt} does: last match wins. */
  private static Marker markerAt(List<Marker> markers, int x, int y) {
    for (var marker : markers.reversed()) {
      if (marker.bounds().contains(x, y)) {
        return marker;
      }
    }
    return null;
  }

  @Test
  void topMostLayerMarkerIsFoundFirst() {
    var background = token("background");
    var object = token("object");
    var hidden = token("hidden");

    var positions = new EnumMap<Zone.Layer, List<ZoneViewModel.TokenPosition>>(Zone.Layer.class);
    var visible = new EnumMap<Zone.Layer, Set<GUID>>(Zone.Layer.class);
    for (var layer : Zone.Layer.values()) {
      positions.put(layer, List.of());
      visible.put(layer, Set.of());
    }
    positions.put(Zone.Layer.BACKGROUND, position(background));
    visible.put(Zone.Layer.BACKGROUND, Set.of(background.getId()));
    positions.put(Zone.Layer.OBJECT, position(object));
    visible.put(Zone.Layer.OBJECT, Set.of(object.getId()));
    positions.put(Zone.Layer.GM, position(hidden));
    visible.put(Zone.Layer.GM, Set.of(hidden.getId()));

    var markers = new ArrayList<Marker>();
    ZoneViewModel.addMarkers(markers, positions, visible, true);

    assertEquals(3, markers.size());
    assertEquals("hidden", markerAt(markers, 10, 10).name());
  }

  @Test
  void objectBeatsBackgroundWhenHiddenLayerIsEmpty() {
    var background = token("background");
    var object = token("object");

    var positions = new EnumMap<Zone.Layer, List<ZoneViewModel.TokenPosition>>(Zone.Layer.class);
    var visible = new EnumMap<Zone.Layer, Set<GUID>>(Zone.Layer.class);
    for (var layer : Zone.Layer.values()) {
      positions.put(layer, List.of());
      visible.put(layer, Set.of());
    }
    positions.put(Zone.Layer.BACKGROUND, position(background));
    visible.put(Zone.Layer.BACKGROUND, Set.of(background.getId()));
    positions.put(Zone.Layer.OBJECT, position(object));
    visible.put(Zone.Layer.OBJECT, Set.of(object.getId()));

    var markers = new ArrayList<Marker>();
    ZoneViewModel.addMarkers(markers, positions, visible, true);

    assertEquals("object", markerAt(markers, 10, 10).name());
  }

  private static List<ZoneViewModel.TokenPosition> position(Token token) {
    return List.of(new ZoneViewModel.TokenPosition(token, BOUNDS, new Area(BOUNDS)));
  }
}
