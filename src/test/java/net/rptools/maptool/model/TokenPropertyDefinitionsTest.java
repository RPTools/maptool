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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import net.rptools.maptool.model.TokenPropertyDefinitions.NameProblem;
import net.rptools.maptool.model.permissions.Permissions;
import org.junit.jupiter.api.Test;

class TokenPropertyDefinitionsTest {
  @Test
  void namesAreRequiredAndComparedIgnoringCaseWithinTheList() {
    var properties =
        List.of(new TokenProperty("Morale"), new TokenProperty(" "), new TokenProperty("morale"));

    assertEquals(
        List.of(new NameProblem(1, -1), new NameProblem(2, 0)),
        TokenPropertyDefinitions.validateNames(properties));
    assertEquals(0, TokenPropertyDefinitions.findName(properties, "MORALE", 2));
    assertEquals(-1, TokenPropertyDefinitions.findName(properties.subList(0, 1), "MORALE", 0));
  }

  @Test
  void equalityUsesDefinitionFieldsAndOrder() {
    var morale = new TokenProperty("Morale");
    var corruption = new TokenProperty("Corruption");
    var copy = new TokenProperty(morale);
    assertTrue(
        TokenPropertyDefinitions.sameDefinitions(
            List.of(morale, corruption), List.of(copy, new TokenProperty(corruption))));
    assertFalse(
        TokenPropertyDefinitions.sameDefinitions(
            List.of(morale, corruption), List.of(corruption, morale)));
    copy.setEditorEditPermission(Permissions.GM);
    assertFalse(TokenPropertyDefinitions.sameDefinitions(List.of(morale), List.of(copy)));
  }
}
