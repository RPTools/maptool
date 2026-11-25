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

import java.util.Optional;
import java.util.Set;
import net.rptools.lib.MD5Key;
import net.rptools.maptool.model.gamedata.proto.DataStoreDto;

/**
 * Interface for a data store. Classes that implement this interfaces may be proxied by other
 * classes that are responsible for replicating the data to other clients, as such they should not
 * call any of their own public methods. or they risk sending superfluous data to other clients.
 */
public interface DataStore {
  Optional<Namespace> getNamespace(String type, String namespace);

  Namespace ensureNamespace(String type, String namespace);

  /**
   * Removes the namespace from the DataStore.
   *
   * @param propertyType the propertyType of the namespace.
   * @param namespace the namespace to remove.
   */
  void removeNamespace(String propertyType, String namespace);

  /**
   * Returns the types of properties that are stored in this data store.
   *
   * @return the types of properties that are stored in this data store.
   */
  Set<String> getPropertyTypes();

  /**
   * Returns the namespaces of properties that are stored in this data store for a specific
   * propertyType.
   *
   * @param type the propertyType of properties to get the namespaces of.
   * @return the namespaces of properties that are stored in this data store for a specific
   *     propertyType.
   */
  Set<String> getPropertyNamespaces(String type);

  /**
   * Returns the data transfer object representation of the data in the store.
   *
   * @return a data transfer object representation of the data.
   */
  DataStoreDto toDto();

  /**
   * Returns all of the {@link MD5Key} of assets in the DataStore.
   *
   * @return a set of all of the {@link MD5Key} of assets in the data store.
   */
  Set<MD5Key> getAssets();

  /** Removes all the data in the DataStore. */
  void clear();
}
