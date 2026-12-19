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
package net.rptools.maptool.model;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** A pointer carries the name it shows, apart from the name of the player it belongs to. */
class PointerTest {
  @Test
  void displayNameSurvivesTheDto() {
    var pointer = new Pointer(new Zone(), 10, 20, 0, Pointer.Type.SPEECH_BUBBLE, "Gandalf");

    var copy = Pointer.fromDto(pointer.toDto());

    assertEquals("Gandalf", copy.getDisplayName());
    assertEquals(Pointer.Type.SPEECH_BUBBLE, copy.getType());
    assertEquals(10, copy.getX());
    assertEquals(20, copy.getY());
  }

  @Test
  void pointerSentWithoutDisplayNameHasNone() {
    var dto =
        new Pointer(new Zone(), 1, 2, 0, Pointer.Type.ARROW, "x")
            .toDto().toBuilder().clearDisplayName().build();

    assertEquals("", Pointer.fromDto(dto).getDisplayName());
  }
}
