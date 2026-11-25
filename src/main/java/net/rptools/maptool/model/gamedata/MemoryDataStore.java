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

import java.util.*;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import net.rptools.lib.MD5Key;
import net.rptools.maptool.model.gamedata.data.DataType;
import net.rptools.maptool.model.gamedata.proto.DataStoreDto;

/** Class that implements the DataStore interface. */
public class MemoryDataStore implements DataStore {
  /**
   * Persisted tag for the MemoryDataStore, as it's the only data store currently supported it will
   * be the default, this may change in the future.
   */
  private static final String DATA_STORE_TYPE_NAME = "default";

  private record PropertyTypeNamespace(String propertyType, String namespace) {}

  /**
   * Projection of the keys in {@link #namespaces} for easy access to types and namespace names.
   *
   * <p>Access must be guarded by {@link #readLock} and {@link #writeLock} depending on whether the
   * map is being updated or not.
   */
  private final Map<String, Set<String>> propertyTypeNamespaceMap = new HashMap<>();

  /**
   * Maps types and namespace names to namespaces.
   *
   * <p>Access must be guarded by {@link #readLock} and {@link #writeLock} depending on whether the
   * map is being updated or not.
   */
  private final Map<PropertyTypeNamespace, Namespace> namespaces = new HashMap<>();

  private final Lock readLock;

  private final Lock writeLock;

  /** Creates a new MemoryDataStore. */
  MemoryDataStore() {
    var rwLock = new ReentrantReadWriteLock();
    readLock = rwLock.readLock();
    writeLock = rwLock.writeLock();
  }

  private <T> T read(Supplier<T> task) {
    readLock.lock();
    try {
      return task.get();
    } finally {
      readLock.unlock();
    }
  }

  private <T> T write(Supplier<T> task) {
    writeLock.lock();
    try {
      return task.get();
    } finally {
      writeLock.unlock();
    }
  }

  @Override
  public Optional<Namespace> getNamespace(String type, String namespace) {
    return read(
        () -> Optional.ofNullable(namespaces.get(new PropertyTypeNamespace(type, namespace))));
  }

  @Override
  public Namespace ensureNamespace(String type, String namespace) {
    // Happy path: the namespace could already exist, so try to grab it under a read lock.
    var existing = getNamespace(type, namespace);
    if (existing.isPresent()) {
      return existing.get();
    }

    /*
     * Sad path: the namespace did not exist. Now we might have to insert one. It's also possible
     * another thread snuck in and already did that, hence the use of `.computeIfAbsent()`.
     */
    return write(
        () -> {
          var newNs =
              namespaces.computeIfAbsent(
                  new PropertyTypeNamespace(type, namespace),
                  key -> new MemoryDataStoreNamespace(type, namespace));
          propertyTypeNamespaceMap.computeIfAbsent(type, key -> new HashSet<>()).add(namespace);
          return newNs;
        });
  }

  @Override
  public Set<String> getPropertyTypes() {
    return read(() -> new HashSet<>(propertyTypeNamespaceMap.keySet()));
  }

  @Override
  public Set<String> getPropertyNamespaces(String type) {
    return read(
        () -> {
          var propertyTypeNamespace = propertyTypeNamespaceMap.get(type);
          if (propertyTypeNamespace != null) {
            return new HashSet<>(propertyTypeNamespace);
          } else {
            return new HashSet<>();
          }
        });
  }

  @Override
  public DataStoreDto toDto() {
    return read(
        () -> {
          var builder = DataStoreDto.newBuilder();
          builder.setDataStoreType(DATA_STORE_TYPE_NAME);
          for (var namespace : namespaces.values()) {
            builder.addData(namespace.toDto());
          }
          return builder.build();
        });
  }

  @Override
  public Set<MD5Key> getAssets() {
    return read(
        () ->
            namespaces.values().stream()
                .flatMap(ns -> ns.getProperties().stream())
                .filter(d -> d.getDataType() == DataType.ASSET)
                .map(a -> a.asAsset().getMD5Key())
                .collect(Collectors.toSet()));
  }

  @Override
  public void clear() {
    write(
        () -> {
          propertyTypeNamespaceMap.clear();
          namespaces.clear();
          return null;
        });
  }

  @Override
  public void removeNamespace(String propertyType, String namespace) {
    write(
        () -> {
          namespaces.remove(new PropertyTypeNamespace(propertyType, namespace));
          return null;
        });
  }
}
