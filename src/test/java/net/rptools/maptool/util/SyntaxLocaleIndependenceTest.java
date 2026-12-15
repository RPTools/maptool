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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Locale;
import net.rptools.maptool.model.CategorizedLights;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Keywords in the light syntax are parsed and written using enum names, which must not depend on
 * the default locale.
 */
class SyntaxLocaleIndependenceTest {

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
  void lightShapeKeywordsRoundTripInTurkishLocale() {
    var parser = new LightSyntax();
    var input =
        """
        Generic
        ----
        Candle: circle 5 10#000000
        """;

    var lights = parser.parseCategorizedLights(input, new CategorizedLights());
    assertEquals(1, lights.getCategory("Generic").orElseThrow().lights().size());

    // "CIRCLE".toLowerCase() would produce a dotless i in Turkish, which cannot be parsed again.
    var text = parser.stringifyCategorizedLights(lights);
    assertTrue(text.contains("circle"), text);
    var reparsed = parser.parseCategorizedLights(text, new CategorizedLights());
    assertEquals(1, reparsed.getCategory("Generic").orElseThrow().lights().size());
  }
}
