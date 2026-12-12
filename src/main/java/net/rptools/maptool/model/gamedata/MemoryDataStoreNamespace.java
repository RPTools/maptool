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

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.Supplier;
import net.rptools.maptool.model.gamedata.data.DataType;
import net.rptools.maptool.model.gamedata.data.DataValue;
import net.rptools.maptool.model.gamedata.data.DataValueFactory;
import net.rptools.maptool.model.gamedata.proto.GameDataDto;

/** Class that implements the DataStore interface. */
public class MemoryDataStoreNamespace implements Namespace {
  private final String type;
  private final String namespace;

  /**
   * Maps all the namespace data from property names to typed values.
   *
   * <p>All reads of this map must be done under {@link #readLock}, and all writes must be done
   * under the {@link #writeLock}. For convenience, the methods {@link #read(Supplier)} and {@link
   * #write(Supplier)} can execute any task under these locks.
   *
   * <p>The locks are only needed because we need "bulk" operations like {@link #getProperties()}
   * which {@link java.util.concurrent.ConcurrentHashMap} cannot meaningfully support. Were it not
   * for that, we could just use a {@code ConcurrentHashMap} and not bother with locks.
   */
  private final Map<String, DataValue> namespaceDataMap = new HashMap<>();

  private final Lock readLock;

  private final Lock writeLock;

  /** Creates a new MemoryDataStore. */
  MemoryDataStoreNamespace(String type, String namespace) {
    this.type = type;
    this.namespace = namespace;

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
  public String getType() {
    return type;
  }

  @Override
  public String getName() {
    return namespace;
  }

  @Override
  public DataValue getProperty(String name) {
    return read(
        () -> {
          var value = namespaceDataMap.get(name);
          if (value == null) {
            value = DataValueFactory.undefined(name);
          }
          return value;
        });
  }

  @Override
  public Set<DataValue> getProperties() {
    return read(() -> new HashSet<>(namespaceDataMap.values()));
  }

  @Override
  public DataValue setProperty(DataValue value) {
    return write(
        () ->
            namespaceDataMap.compute(
                value.getName(),
                (key, existing) -> {
                  if (existing == null || existing.getDataType() == DataType.UNDEFINED) {
                    // Easy. Nothing to convert.
                    return value;
                  }

                  // Need to convert to the existing data type.
                  return DataType.convert(value, existing.getDataType());
                }));
  }

  @Override
  public boolean setPropertyIfNotSet(DataValue value) {
    return write(
        () -> {
          var existing = namespaceDataMap.get(value.getName());
          if (existing != null && !existing.isUndefined()) {
            // Already set.
            return false;
          }

          namespaceDataMap.put(value.getName(), value);
          return true;
        });
  }

  @Override
  public void removeProperty(String name) {
    write(() -> namespaceDataMap.remove(name));
  }

  @Override
  public GameDataDto toDto() {
    var entryBuilder = GameDataDto.newBuilder();
    entryBuilder.setType(type);
    entryBuilder.setNamespace(namespace);
    for (var data : getProperties()) {
      entryBuilder.addValues(data.toDto());
    }
    return entryBuilder.build();
  }
}
