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
import net.rptools.maptool.client.MapTool;
import net.rptools.maptool.model.gamedata.proto.DataStoreDto;

class DataStoreUpdateClientsProxy implements DataStore {
  private final DataStore dataStore;

  public DataStoreUpdateClientsProxy(DataStore delegate) {
    this.dataStore = delegate;
  }

  @Override
  public Namespace ensureNamespace(String type, String namespace) {
    // The others already have a namespace that exists here, and values set on it are sent as
    // they're set, so only a new one is sent. Two threads creating the same one at once may
    // both send it, which does no harm.
    var existing = dataStore.getNamespace(type, namespace);
    if (existing.isPresent()) {
      return new UpdateClientsProxyNamespace(existing.get());
    }
    var ns = dataStore.ensureNamespace(type, namespace);
    MapTool.serverCommand().updateDataNamespace(ns.toDto());
    return new UpdateClientsProxyNamespace(ns);
  }

  @Override
  public Optional<Namespace> getNamespace(String type, String namespace) {
    return dataStore.getNamespace(type, namespace).map(UpdateClientsProxyNamespace::new);
  }

  @Override
  public Set<String> getPropertyTypes() {
    return dataStore.getPropertyTypes();
  }

  @Override
  public Set<String> getPropertyNamespaces(String type) {
    return dataStore.getPropertyNamespaces(type);
  }

  @Override
  public DataStoreDto toDto() {
    return dataStore.toDto();
  }

  @Override
  public Set<MD5Key> getAssets() {
    return dataStore.getAssets();
  }

  @Override
  public void clear() {
    dataStore.clear();
    MapTool.serverCommand().removeDataStore();
  }
}
