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
package net.rptools.maptool.model.library;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Locale;
import net.rptools.maptool.model.Token;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Case-insensitive library names must not depend on the default locale. */
class LibraryCaseInsensitivityTest {

  private Locale originalLocale;

  @BeforeEach
  void setTurkishLocale() {
    originalLocale = Locale.getDefault();
    Locale.setDefault(Locale.forLanguageTag("tr-TR"));
  }

  @AfterEach
  void restoreLocale() {
    Locale.setDefault(originalLocale);
  }

  @Test
  void libTokenNamePrefixIsCaseInsensitiveInTurkishLocale() {
    assertTrue(Token.isValidLibTokenName("LIB:MyLibrary"));
    assertTrue(Token.isValidLibTokenName("Lib:MyLibrary"));
  }

  @Test
  void reservedLibraryNamesAreCaseInsensitiveInTurkishLocale() {
    var manager = new LibraryManager();
    assertTrue(manager.usesReservedName("INTERNAL"));
    assertTrue(manager.usesReservedPrefix("INTERNAL.foo"));
    assertTrue(manager.usesReservedPrefix("Standard.foo"));
  }
}
