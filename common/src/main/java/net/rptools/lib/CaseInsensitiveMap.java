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
package net.rptools.lib;

import java.util.AbstractMap;
import java.util.AbstractSet;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * A map with {@link String} keys that are compared without regard to case.
 *
 * <p>Keys are normalized with {@link Locale#ROOT}, so lookups behave identically regardless of the
 * default locale of the JVM. This matters for locales such as Turkish, where the default-locale
 * lower case of {@code I} is the dotless {@code ı}. The original spelling of each key is retained,
 * and the most recently used spelling wins when a key is put again with different case.
 *
 * <p>This map is not synchronized and does not permit {@code null} keys.
 *
 * @param <V> the type of values stored in the map
 */
public class CaseInsensitiveMap<V> extends AbstractMap<String, V> {
  private final Map<String, Entry<String, V>> store = new HashMap<>();

  /** Entry whose value writes through to this map's storage. */
  private static final class KeyValue<V> implements Map.Entry<String, V> {
    private final String key;
    private V value;

    private KeyValue(String key, V value) {
      this.key = key;
      this.value = value;
    }

    @Override
    public String getKey() {
      return key;
    }

    @Override
    public V getValue() {
      return value;
    }

    @Override
    public V setValue(V newValue) {
      V old = value;
      value = newValue;
      return old;
    }

    @Override
    public boolean equals(Object o) {
      return o instanceof Map.Entry<?, ?> other
          && key.equals(other.getKey())
          && Objects.equals(value, other.getValue());
    }

    @Override
    public int hashCode() {
      return key.hashCode() ^ Objects.hashCode(value);
    }
  }

  /**
   * Normalizes a key for storage and lookup.
   *
   * @param key the key to normalize
   * @return the normalized key, or {@code null} if the key is not a string
   */
  private static String normalize(Object key) {
    return key instanceof String s ? s.toLowerCase(Locale.ROOT) : null;
  }

  @Override
  public int size() {
    return store.size();
  }

  @Override
  public boolean containsKey(Object key) {
    String normalized = normalize(key);
    return normalized != null && store.containsKey(normalized);
  }

  @Override
  public V get(Object key) {
    String normalized = normalize(key);
    Entry<String, V> entry = normalized == null ? null : store.get(normalized);
    return entry == null ? null : entry.getValue();
  }

  @Override
  public V put(String key, V value) {
    String normalized = normalize(Objects.requireNonNull(key, "key"));
    Entry<String, V> old = store.put(normalized, new KeyValue<>(key, value));
    return old == null ? null : old.getValue();
  }

  @Override
  public V remove(Object key) {
    String normalized = normalize(key);
    Entry<String, V> old = normalized == null ? null : store.remove(normalized);
    return old == null ? null : old.getValue();
  }

  @Override
  public void clear() {
    store.clear();
  }

  @Override
  public Set<Entry<String, V>> entrySet() {
    return new AbstractSet<>() {
      @Override
      public Iterator<Entry<String, V>> iterator() {
        return store.values().iterator();
      }

      @Override
      public int size() {
        return store.size();
      }
    };
  }
}
