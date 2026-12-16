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
package net.rptools.maptool.client.functions;

import java.math.BigDecimal;
import java.util.List;
import net.rptools.maptool.client.MapTool;
import net.rptools.maptool.language.I18N;
import net.rptools.maptool.model.InitiativeList;
import net.rptools.maptool.model.Token;
import net.rptools.maptool.model.Zone;
import net.rptools.maptool.util.FunctionUtil;
import net.rptools.parser.Parser;
import net.rptools.parser.ParserException;
import net.rptools.parser.VariableResolver;
import net.rptools.parser.function.AbstractFunction;

/**
 * Remove a token from initiative
 *
 * @author Jay
 */
public class TokenRemoveFromInitiativeFunction extends AbstractFunction {

  /** Handle adding one, all, all PCs or all NPC tokens. */
  private TokenRemoveFromInitiativeFunction() {
    super(0, 2, "removeFromInitiative");
  }

  /** singleton instance of this function */
  private static final TokenRemoveFromInitiativeFunction instance =
      new TokenRemoveFromInitiativeFunction();

  /**
   * @return singleton instance
   */
  public static TokenRemoveFromInitiativeFunction getInstance() {
    return instance;
  }

  /**
   * @see AbstractFunction#childEvaluate(Parser, VariableResolver, String, List)
   */
  @Override
  public Object childEvaluate(
      Parser parser, VariableResolver resolver, String functionName, List<Object> args)
      throws ParserException {

    var tokenAndZone = FunctionUtil.getTokenAndZoneFromParam(resolver, functionName, args, 0, 1);
    Zone zone = tokenAndZone.getValue0();
    Token token = tokenAndZone.getValue1();
    if (!MapTool.getParser().isMacroTrusted()) {
      if (!MapTool.getFrame().getInitiativePanel().hasOwnerPermission(token)) {
        String message = I18N.getText("macro.function.initiative.gmOnly", functionName);
        if (MapTool.getFrame().getInitiativePanel().isOwnerPermissions())
          message = I18N.getText("macro.function.initiative.gmOrOwner", functionName);
        throw new ParserException(message);
      } // endif
    }

    InitiativeList list = zone.getInitiativeList();
    List<Integer> tokens = list.indexOf(token);
    list.startUnitOfWork();
    for (int i = tokens.size() - 1; i >= 0; i--) list.removeToken(tokens.get(i));
    list.finishUnitOfWork();
    return new BigDecimal(tokens.size());
  }
}
