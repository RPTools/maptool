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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public class CaseInsensitiveMapTest {

  private Locale originalLocale;

  @BeforeEach
  public void setTurkishLocale() {
    originalLocale = Locale.getDefault();
    Locale.setDefault(Locale.forLanguageTag("tr-TR"));
  }

  @AfterEach
  public void restoreLocale() {
    Locale.setDefault(originalLocale);
  }

  @Test
  public void lookupIgnoresCaseInTurkishLocale() {
    var map = new CaseInsensitiveMap<Integer>();
    map.put("TITLE", 1);

    assertEquals(1, map.get("title"));
    assertEquals(1, map.get("Title"));
    assertTrue(map.containsKey("tItLe"));
    assertEquals(1, map.size());
  }

  @Test
  public void putWithDifferentCaseReplacesValueAndKeepsLatestSpelling() {
    var map = new CaseInsensitiveMap<Integer>();
    map.put("Item", 1);

    assertEquals(1, map.put("ITEM", 2));
    assertEquals(1, map.size());
    assertEquals(2, map.get("item"));
    assertEquals(Set.of("ITEM"), map.keySet());
  }

  @Test
  public void removeAndClear() {
    var map = new CaseInsensitiveMap<String>();
    map.put("A", "a");
    map.put("B", "b");

    assertEquals("a", map.remove("a"));
    assertNull(map.remove("a"));
    assertFalse(map.containsKey("A"));

    map.clear();
    assertTrue(map.isEmpty());
  }

  @Test
  public void entrySetWritesThroughAndIteratorRemoves() {
    var map = new CaseInsensitiveMap<Integer>();
    map.put("one", 1);
    map.put("two", 2);

    for (var entry : map.entrySet()) {
      entry.setValue(entry.getValue() * 10);
    }
    assertEquals(10, map.get("ONE"));
    assertEquals(20, map.get("TWO"));

    map.entrySet().removeIf(e -> e.getKey().equals("one"));
    assertEquals(List.of("two"), List.copyOf(map.keySet()));
  }

  @Test
  public void nonStringKeysAreNeverFoundAndNullKeysAreRejected() {
    var map = new CaseInsensitiveMap<Integer>();
    map.put("a", 1);

    assertNull(map.get(1));
    assertFalse(map.containsKey(null));
    assertNull(map.remove(1));
    assertThrows(NullPointerException.class, () -> map.put(null, 1));
  }
}
