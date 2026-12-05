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

import java.util.List;
import javax.annotation.Nullable;
import net.rptools.maptool.client.MapTool;
import net.rptools.maptool.language.I18N;
import net.rptools.maptool.model.Token;
import net.rptools.maptool.model.Zone;
import net.rptools.maptool.util.FunctionUtil;
import net.rptools.parser.Parser;
import net.rptools.parser.ParserException;
import net.rptools.parser.VariableResolver;
import net.rptools.parser.function.AbstractFunction;

public class TokenNameFunction extends AbstractFunction {
  /** Singleton instance. */
  private static final TokenNameFunction instance = new TokenNameFunction();

  private TokenNameFunction() {
    super(0, 3, "getName", "setName");
  }

  /**
   * Gets the instance of Name.
   *
   * @return the instance of name.
   */
  public static TokenNameFunction getInstance() {
    return instance;
  }

  @Override
  public Object childEvaluate(
      Parser parser, VariableResolver resolver, String functionName, List<Object> args)
      throws ParserException {
    if (functionName.equalsIgnoreCase("getName")) {
      FunctionUtil.checkNumberParam(functionName, args, 0, 2);
      Token token = FunctionUtil.getTokenFromParam(resolver, functionName, args, 0, 1);
      return token.getName();
    } else if ("setName".equalsIgnoreCase(functionName)) {
      FunctionUtil.checkNumberParam(functionName, args, 1, 3);
      String name = args.get(0).toString();
      var tokenAndZone = FunctionUtil.getTokenAndZoneFromParam(resolver, functionName, args, 1, 2);
      Zone zone = tokenAndZone.getValue0();
      Token token = tokenAndZone.getValue1();

      if (args.get(0).toString().equals("")) {
        throw new ParserException(
            I18N.getText("macro.function.tokenName.emptyTokenNameForbidden", "setName"));
      }
      setName(zone, token, name);
      return token.getName();
    } else {
      throw new ParserException(
          I18N.getText("macro.function.general.unknownFunction", functionName));
    }
  }

  /**
   * Gets the name of the token.
   *
   * @param token the token to get the name of.
   * @return the name of the token.
   */
  public static String getName(Token token) {
    return token.getName();
  }

  /**
   * Validates the name, sets the name of the token, and updates the server.
   *
   * <p>There is a potential exposure of information to the player in this method: through repeated
   * attempts to name a token they own to another name, they could determine which token names the
   * GM is already using. Fortunately, the showError() call makes this extremely unlikely due to the
   * interactive nature of a failure.
   *
   * @param token The token to set the name of.
   * @param name the name of the token.
   * @throws ParserException if an error occurs.
   */
  public static void setName(@Nullable Zone zone, Token token, String name) throws ParserException {
    validateTokenName(zone, token, name);
    MapTool.serverCommand().setTokenName(token, name);
  }

  private static void validateTokenName(@Nullable Zone zone, Token token, String name)
      throws ParserException {
    if (zone == null) {
      // Nothing to conflict with.
      return;
    }
    if (MapTool.getPlayer().isGM() || MapTool.getParser().isMacroTrusted()) {
      // GMs can do what they want.
      return;
    }

    // Don't let players name a token the same as another token.
    for (Token other : zone.getAllTokens()) {
      String curTokenName = other.getName();
      if (curTokenName.equalsIgnoreCase(name) && !(other.equals(token))) {
        MapTool.showError(I18N.getText("Token.error.unableToRename", name));
        throw new ParserException(I18N.getText("Token.error.unableToRename", name));
      }
    }
  }
}
