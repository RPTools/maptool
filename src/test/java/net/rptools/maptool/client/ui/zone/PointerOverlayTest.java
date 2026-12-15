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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import javax.swing.SwingUtilities;
import net.rptools.maptool.client.events.PlayerDisconnected;
import net.rptools.maptool.events.MapToolEventBus;
import net.rptools.maptool.model.Pointer;
import net.rptools.maptool.model.Zone;
import net.rptools.maptool.model.player.Player;
import net.rptools.maptool.server.proto.PlayerDto;
import org.junit.jupiter.api.Test;

class PointerOverlayTest {
  private static Player player(String name) {
    return Player.fromDto(
        PlayerDto.newBuilder().setName(name).setRole(Player.Role.PLAYER.name()).build());
  }

  private static void disconnect(Player player) throws Exception {
    new MapToolEventBus().getMainEventBus().post(new PlayerDisconnected(player));
    // The overlay removes the pointer on the event dispatch thread; wait for it.
    SwingUtilities.invokeAndWait(() -> {});
  }

  @Test
  void disconnectedPlayersPointerIsRemoved() throws Exception {
    var overlay = new PointerOverlay();
    var pointer = new Pointer(new Zone(), 10, 20, 0, Pointer.Type.ARROW);
    overlay.addPointer("Alice", pointer);
    overlay.addPointer("Bob", pointer);

    disconnect(player("Alice"));

    assertNull(overlay.getPointer("Alice"));
    assertNotNull(overlay.getPointer("Bob"));
  }

  @Test
  void movePointerMovesPointerRegisteredUnderSpeechName() {
    var overlay = new PointerOverlay();
    var pointer = new Pointer(new Zone(), 10, 20, 0, Pointer.Type.SPEECH_BUBBLE);
    overlay.addPointer("Gandalf", pointer);

    assertTrue(overlay.movePointer("Gandalf", 30, 40));

    assertEquals(30, pointer.getX());
    assertEquals(40, pointer.getY());
  }

  @Test
  void movePointerIgnoresUnknownName() {
    var overlay = new PointerOverlay();
    var pointer = new Pointer(new Zone(), 10, 20, 0, Pointer.Type.SPEECH_BUBBLE);
    overlay.addPointer("Gandalf", pointer);

    assertFalse(overlay.movePointer("Alice", 30, 40));

    assertEquals(10, pointer.getX());
    assertEquals(20, pointer.getY());
  }
}
