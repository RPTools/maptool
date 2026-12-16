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

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Locale;
import net.rptools.maptool.client.macro.MacroLocationFactory;
import net.rptools.maptool.model.Token;
import net.rptools.parser.ParserException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Macro function names and variable names are case-insensitive. That must hold regardless of the
 * default locale; in Turkish, the default-locale lower case of {@code I} is the dotless {@code ı}.
 */
class MacroLocaleIndependenceTest {

  private static final MapToolLineParser parser = MapTool.getParser();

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

  private String parseLine(String line) throws ParserException {
    return parseLine(line, new MapToolVariableResolver(null));
  }

  private String parseLine(String line, MapToolVariableResolver resolver) throws ParserException {
    var loc = MacroLocationFactory.getInstance().createChatLocation();
    var context = new MapToolMacroContext("test", loc, true);
    return parser.parseLine(resolver, line, context);
  }

  @Test
  void functionNameWithUppercaseIResolvesInTurkishLocale() throws ParserException {
    // The example from the bug report.
    assertEquals("4", parseLine("[r: ceIl(3.4)]"));
    assertEquals("4", parseLine("[r: CEIL(3.4)]"));
    assertEquals("4", parseLine("[r: ceil(3.4)]"));
  }

  @Test
  void functionRegisteredWithUppercaseIResolvesInTurkishLocale() throws ParserException {
    // The function is registered as "If", which is lower-cased to "ıf" in the Turkish locale.
    assertEquals("yes", parseLine("[r: if(1 == 1, 'yes', 'no')]"));
    assertEquals("yes", parseLine("[r: If(1 == 1, 'yes', 'no')]"));
    assertEquals("yes", parseLine("[r: IF(1 == 1, 'yes', 'no')]"));
  }

  @Test
  void variableNamesAreCaseInsensitiveInTurkishLocale() throws ParserException {
    assertEquals("5", parseLine("[h: ITEM = 5][r: item]"));
    assertEquals("5", parseLine("[h: item = 5][r: ITEM]"));
    assertEquals("5", parseLine("[h: Item = 5][r: iTEM]"));
  }

  @Test
  void rollOptionsCarryTurkishCharactersInTheirBodies() throws ParserException {
    // Roll option names are matched with ASCII case-insensitive patterns, so their upper-case
    // spelling must also work here. The bodies exercise every Turkish letter that differs from
    // its ASCII counterpart (İ, Ğ, Ö, Ş, Ü).
    assertEquals("İĞÖŞÜ, İĞÖŞÜ", parseLine("[r, COUNT(2): 'İĞÖŞÜ']"));
    assertEquals("İĞÖŞÜ", parseLine("[r, IF('İĞÖŞÜ' == 'İĞÖŞÜ'): 'İĞÖŞÜ'; 'no']"));
    assertEquals("İĞÖŞÜ", parseLine("[r, FOREACH(part, 'İĞÖŞÜ'): part]"));
  }

  @Test
  void specialVariablesAndTokenNamesCarryTurkishCharacters() throws ParserException {
    // roll.count is maintained by the COUNT roll option and counts from 0.
    assertEquals("0, 1", parseLine("[r, COUNT(2): roll.count]"));

    // token.name is a special variable; its value keeps the Turkish letters unchanged.
    Token token = new Token();
    token.setName("İĞÖŞÜ");
    assertEquals("İĞÖŞÜ", parseLine("[r: token.name]", new MapToolVariableResolver(token)));
  }
}
