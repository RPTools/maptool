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
package net.rptools.maptool.server;

import com.github.luben.zstd.Zstd;
import com.google.protobuf.InvalidProtocolBufferException;
import java.util.LinkedHashMap;
import java.util.Map;
import net.rptools.maptool.model.gamedata.proto.DataStoreDto;
import net.rptools.maptool.model.gamedata.proto.GameDataDto;
import net.rptools.maptool.model.gamedata.proto.GameDataValueDto;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * The server's own copy of the game data, which it sends to each player who joins.
 *
 * <p>The server never reads game data values: it applies the updates clients send, and hands the
 * whole store to joining players. So each value is held as its {@link GameDataValueDto}, compressed
 * with zstd, and is only decompressed when the store is sent. For a framework with a large
 * compendium this is a small fraction of the memory the same data takes as {@code DataValue}s.
 *
 * <p>Updates follow {@code MemoryDataStore} as clients apply them through {@code GameDataImporter}:
 * a namespace must exist before a value is set in it, a value replaces the one of the same name,
 * and clearing a namespace removes its values but keeps the namespace. Clients convert a value to
 * the existing property's type before sending it, so the server stores what it receives.
 *
 * <p>Asset values are kept as their asset id; nothing here waits for an asset.
 *
 * <p>All methods are thread safe.
 */
public final class ServerGameData {
  private static final Logger log = LogManager.getLogger(ServerGameData.class);

  /** The zstd level; 3 is zstd's default, a good balance of size and speed. */
  private static final int COMPRESSION_LEVEL = 3;

  /** The data store type sent with the store, the same as a client's default store. */
  private static final String DATA_STORE_TYPE = "default";

  /** Property type, then namespace, then property name, to the compressed value. */
  private final Map<String, Map<String, Map<String, byte[]>>> data = new LinkedHashMap<>();

  /**
   * Replaces everything held with the given store.
   *
   * @param store the store to hold.
   */
  public synchronized void replace(DataStoreDto store) {
    data.clear();
    add(store);
  }

  /**
   * Adds a store's namespaces and values, as a client imports an {@code UPDATE_DATA_STORE_MSG}.
   *
   * @param store the store to add.
   */
  public synchronized void add(DataStoreDto store) {
    for (var namespace : store.getDataList()) {
      add(namespace);
    }
  }

  /**
   * Adds a namespace, creating it if needed, and its values, as a client imports an {@code
   * UPDATE_DATA_NAMESPACE_MSG}.
   *
   * @param namespace the namespace to add.
   */
  public synchronized void add(GameDataDto namespace) {
    var values = namespace(namespace.getType(), namespace.getNamespace());
    for (var value : namespace.getValuesList()) {
      values.put(value.getName(), Zstd.compress(value.toByteArray(), COMPRESSION_LEVEL));
    }
  }

  /**
   * Sets a value, as a client imports an {@code UPDATE_DATA_MSG}. A value for a namespace that does
   * not exist is ignored, as clients refuse it.
   *
   * @param type the property type.
   * @param namespace the namespace.
   * @param value the value.
   */
  public synchronized void set(String type, String namespace, GameDataValueDto value) {
    var values = data.getOrDefault(type, Map.of()).get(namespace);
    if (values == null) {
      log.warn(
          "Ignoring game data value {} for namespace {} of type {}, which does not exist",
          value.getName(),
          namespace,
          type);
      return;
    }
    values.put(value.getName(), Zstd.compress(value.toByteArray(), COMPRESSION_LEVEL));
  }

  /**
   * Removes a value, as a client applies a {@code REMOVE_DATA_MSG}.
   *
   * @param type the property type.
   * @param namespace the namespace.
   * @param name the name of the value.
   */
  public synchronized void remove(String type, String namespace, String name) {
    var values = data.getOrDefault(type, Map.of()).get(namespace);
    if (values != null) {
      values.remove(name);
    }
  }

  /**
   * Removes a namespace's values but keeps the namespace, as a client applies a {@code
   * REMOVE_DATA_NAMESPACE_MSG}.
   *
   * @param type the property type.
   * @param namespace the namespace.
   */
  public synchronized void clearNamespace(String type, String namespace) {
    var values = data.getOrDefault(type, Map.of()).get(namespace);
    if (values != null) {
      values.clear();
    }
  }

  /** Removes everything, as a client applies a {@code REMOVE_DATA_STORE_MSG}. */
  public synchronized void clear() {
    data.clear();
  }

  /**
   * Returns the whole store, as sent to a joining player.
   *
   * @return the store.
   */
  public synchronized DataStoreDto toDto() {
    var store = DataStoreDto.newBuilder().setDataStoreType(DATA_STORE_TYPE);
    for (var type : data.entrySet()) {
      for (var namespace : type.getValue().entrySet()) {
        var dto = GameDataDto.newBuilder().setType(type.getKey()).setNamespace(namespace.getKey());
        for (var value : namespace.getValue().values()) {
          dto.addValues(decompress(value));
        }
        store.addData(dto);
      }
    }
    return store.build();
  }

  /**
   * Returns how many bytes the compressed values take, for logging.
   *
   * @return the total size of the compressed values.
   */
  public synchronized long compressedSize() {
    long size = 0;
    for (var namespaces : data.values()) {
      for (var values : namespaces.values()) {
        for (var value : values.values()) {
          size += value.length;
        }
      }
    }
    return size;
  }

  private Map<String, byte[]> namespace(String type, String namespace) {
    return data.computeIfAbsent(type, t -> new LinkedHashMap<>())
        .computeIfAbsent(namespace, n -> new LinkedHashMap<>());
  }

  private static GameDataValueDto decompress(byte[] compressed) {
    try {
      return GameDataValueDto.parseFrom(
          Zstd.decompress(compressed, (int) Zstd.getFrameContentSize(compressed)));
    } catch (InvalidProtocolBufferException e) {
      // Only this class writes these bytes, so they always parse.
      throw new IllegalStateException("Stored game data value could not be read", e);
    }
  }
}
