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
package net.rptools.maptool.client;

import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.Map;
import net.rptools.maptool.util.preferences.Preference;
import org.junit.jupiter.api.Test;

public class AppPreferencesTest {

  @Test
  void statusBarStartDelayAndEndPauseUseDifferentKeys() {
    assertNotEquals(
        AppPreferences.scrollStatusStartDelay.getKey(),
        AppPreferences.scrollStatusEndPause.getKey());
  }

  @Test
  void everyPreferenceHasItsOwnKey() throws IllegalAccessException {
    Map<String, String> owners = new HashMap<>();
    for (Field field : AppPreferences.class.getDeclaredFields()) {
      if (!Modifier.isStatic(field.getModifiers())
          || !Preference.class.isAssignableFrom(field.getType())) {
        continue;
      }
      field.setAccessible(true);
      String key = ((Preference<?>) field.get(null)).getKey();
      String previous = owners.put(key, field.getName());
      assertTrue(
          previous == null,
          "Preference key '" + key + "' is used by both " + previous + " and " + field.getName());
    }
  }
}
