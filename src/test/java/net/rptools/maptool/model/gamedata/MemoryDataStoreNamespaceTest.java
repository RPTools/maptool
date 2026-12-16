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
package net.rptools.maptool.model.gamedata;

import static org.junit.jupiter.api.Assertions.assertEquals;

import net.rptools.maptool.model.gamedata.data.DataType;
import net.rptools.maptool.model.gamedata.data.DataValueFactory;
import org.junit.jupiter.api.Test;

public class MemoryDataStoreNamespaceTest {
  @Test
  void emptyValueCanBeUpdated() {
    final String PROPERTY_TYPE = "pt";
    final String NAMESPACE = "ns";
    final String PROPERTY_NAME = "a";

    var withUndefined = new MemoryDataStoreNamespace(PROPERTY_TYPE, NAMESPACE);

    withUndefined.setProperty(DataValueFactory.undefined(PROPERTY_NAME));

    var value0 = withUndefined.getProperty(PROPERTY_NAME);
    assertEquals(DataType.UNDEFINED, value0.getDataType());

    withUndefined.setProperty(DataValueFactory.fromString(PROPERTY_NAME, "1"));

    var value1 = withUndefined.getProperty(PROPERTY_NAME);
    assertEquals(DataType.STRING, value1.getDataType());
    assertEquals("1", value1.asString());
  }
}
