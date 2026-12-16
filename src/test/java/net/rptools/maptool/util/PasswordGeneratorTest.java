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
package net.rptools.maptool.util;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PasswordGeneratorTest {

  private static final String ELIGIBLE =
      new String(PasswordGenerator.ELIGIBLE_CHARACTERS, StandardCharsets.UTF_8);

  private final PasswordGenerator generator = new PasswordGenerator();

  private static void assertOnlyEligibleCharacters(String password) {
    for (char c : password.toCharArray()) {
      assertTrue(ELIGIBLE.indexOf(c) >= 0, "Unexpected character '" + c + "' in " + password);
    }
  }

  @ParameterizedTest
  @ValueSource(ints = {0, 1, 8, 15, 64})
  @DisplayName("getPassword(length) returns a password of exactly that length")
  void testGetPasswordExactLength(int length) {
    assertEquals(length, generator.getPassword(length).length());
  }

  @Test
  @DisplayName("getPassword(length) only uses eligible characters")
  void testGetPasswordUsesEligibleCharacters() {
    for (int i = 0; i < 100; i++) {
      assertOnlyEligibleCharacters(generator.getPassword(50));
    }
  }

  @Test
  @DisplayName("Eligible characters exclude ambiguous characters")
  void testEligibleCharactersExcludeAmbiguous() {
    for (char c : new char[] {'l', 'I', '1', '0', 'O'}) {
      assertEquals(-1, ELIGIBLE.indexOf(c), "Ambiguous character '" + c + "' should be excluded");
    }
  }

  @Test
  @DisplayName("getPassword(min, max) returns a length within the range")
  void testGetPasswordWithinRange() {
    for (int i = 0; i < 200; i++) {
      int length = generator.getPassword(5, 10).length();
      assertTrue(length >= 5 && length <= 10, "Length out of range: " + length);
    }
  }

  @Test
  @DisplayName("getPassword(min, max) with min == max returns that exact length")
  void testGetPasswordMinEqualsMax() {
    assertEquals(12, generator.getPassword(12, 12).length());
  }

  @Test
  @DisplayName("getPassword() uses the default length range")
  void testGetPasswordDefaultRange() {
    for (int i = 0; i < 200; i++) {
      String password = generator.getPassword();
      int length = password.length();
      assertTrue(
          length >= PasswordGenerator.DEFAULT_MIN_PASSWORD_LENGTH
              && length <= PasswordGenerator.DEFAULT_MAX_PASSWORD_LENGTH,
          "Length out of default range: " + length);
      assertOnlyEligibleCharacters(password);
    }
  }

  @Test
  @DisplayName("Generated passwords are not repeated")
  void testGetPasswordIsRandom() {
    Set<String> passwords = new HashSet<>();
    for (int i = 0; i < 50; i++) {
      passwords.add(generator.getPassword(20));
    }
    assertEquals(50, passwords.size());
  }

  @Test
  @DisplayName("getPassword(min, max) throws when max is less than min")
  void testGetPasswordInvalidRange() {
    assertThrows(IllegalArgumentException.class, () -> generator.getPassword(10, 5));
  }
}
