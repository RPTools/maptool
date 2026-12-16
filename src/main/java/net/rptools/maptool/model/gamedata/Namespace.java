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

import java.util.Set;
import net.rptools.maptool.model.gamedata.data.DataValue;
import net.rptools.maptool.model.gamedata.proto.GameDataDto;

/**
 * A library-specific data store.
 *
 * <p>Unlike (the soon-to-be-obsolete) {@link DataStore}, this does not have to look up the type and
 * namespace for each use, making thread safety of the data store itself, as well as initialization,
 * much easier.
 */
public interface Namespace {
  /**
   * @return The library type for the namespace.
   */
  String getType();

  /**
   * @return The name of the namespace.
   */
  String getName();

  /**
   * Returns the value of a property.
   *
   * @param name the name of the property.
   * @return the value of a property.
   */
  DataValue getProperty(String name);

  /**
   * @return all the properties for a type and namespace.
   */
  Set<DataValue> getProperties();

  /**
   * Sets the value of a property.
   *
   * <p>If no there is no existing value, then {@code value} is used as-is to set the value and the
   * data type. Otherwise, {@code value} is converted to the existing data type.
   *
   * @param value the value of the property.
   * @return the value that was set.
   * @throws InvalidDataOperation exception if the value can not be converted to the properties'
   *     data propertyType.
   * @throws InvalidDataOperation exception if the namespace does not exist for the propertyType.
   */
  DataValue setProperty(DataValue value);

  /**
   * Sets the value of a property if it is not already set.
   *
   * @param value The name and value to set.
   * @return {@code true} if the property was set, {@code false} otherwise.
   */
  boolean setPropertyIfNotSet(DataValue value);

  /**
   * Removes a property from the Data store.
   *
   * @param name the name of the property.
   */
  void removeProperty(String name);

  GameDataDto toDto();
}
