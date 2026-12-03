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

import java.util.Map;
import net.rptools.lib.CaseInsensitiveMap;
import net.rptools.parser.Parser;
import net.rptools.parser.function.Function;

/**
 * A {@link Parser} whose function names are matched case-insensitively independent of the default
 * locale.
 *
 * <p>The stock {@link Parser} stores functions in a map that lower-cases names using the default
 * locale. In locales such as Turkish, {@code I} lower-cases to the dotless {@code ı}, so a function
 * such as {@code ceIl} or {@code If} would not be found. This class keeps its own index of
 * functions keyed by {@link java.util.Locale#ROOT} lower-case names and uses it for all lookups.
 */
public class LocaleIndependentParser extends Parser {
  /**
   * Functions by name. Deliberately has no initializer: the {@link Parser} constructors call {@link
   * #addFunction(Function)} before field initializers of this class run, so the map is created
   * lazily by {@link #functionsByName()}.
   */
  private Map<String, Function> functionsByName;

  public LocaleIndependentParser() {
    super();
  }

  public LocaleIndependentParser(boolean addStandardFunctions) {
    super(addStandardFunctions);
  }

  private Map<String, Function> functionsByName() {
    if (functionsByName == null) {
      functionsByName = new CaseInsensitiveMap<>();
    }
    return functionsByName;
  }

  @Override
  public void addFunction(Function function) {
    super.addFunction(function);
    for (String alias : function.getAliases()) {
      functionsByName().put(alias, function);
    }
  }

  @Override
  public Function getFunction(String functionName) {
    return functionName == null ? null : functionsByName().get(functionName);
  }
}
