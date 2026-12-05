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
package net.rptools.dicelib.expression;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.math.BigDecimal;
import java.util.Locale;
import net.rptools.parser.ParserException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Function lookup must not depend on the default locale. */
public class LocaleIndependentParserTest {

  private Locale originalLocale;
  private ExpressionParser parser;

  @BeforeEach
  public void setTurkishLocale() {
    originalLocale = Locale.getDefault();
    Locale.setDefault(Locale.forLanguageTag("tr-TR"));
    RunData.setCurrent(null);
    parser = new ExpressionParser((resolver, name) -> null, (resolver, name) -> null, name -> "");
  }

  @AfterEach
  public void restoreLocale() {
    Locale.setDefault(originalLocale);
    RunData.setCurrent(null);
  }

  @Test
  public void functionLookupIgnoresCaseInTurkishLocale() {
    var p = parser.getParser();
    assertNotNull(p.getFunction("ceil"));
    assertNotNull(p.getFunction("ceIl"));
    assertNotNull(p.getFunction("CEIL"));
    // Registered as "If", which the stock parser lower-cases to a dotless i in Turkish.
    assertNotNull(p.getFunction("if"));
    assertNotNull(p.getFunction("If"));
    assertNotNull(p.getFunction("IF"));
    assertNull(p.getFunction("noSuchFunction"));
    assertNull(p.getFunction(null));
  }

  @Test
  public void evaluatesFunctionsWithMixedCaseInTurkishLocale() throws ParserException {
    assertEquals(new BigDecimal("4"), parser.evaluate("ceIl(3.4)").getValue());
    assertEquals(new BigDecimal("4"), parser.evaluate("CEIL(3.4)").getValue());
    assertEquals(new BigDecimal("1"), parser.evaluate("if(1 == 1, 1, 2)").getValue());
    assertEquals(new BigDecimal("1"), parser.evaluate("IF(1 == 1, 1, 2)").getValue());
  }
}
