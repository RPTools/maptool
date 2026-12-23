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

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.google.gson.TypeAdapter;
import com.google.gson.stream.JsonReader;
import java.io.IOException;
import java.io.StringReader;
import java.math.BigDecimal;
import java.util.*;
import java.util.Locale;
import javax.annotation.Nonnull;
import javax.swing.JOptionPane;
import net.rptools.CaseInsensitiveHashMap;
import net.rptools.lib.StringUtil;
import net.rptools.maptool.client.functions.*;
import net.rptools.maptool.client.functions.json.JSONMacroFunctions;
import net.rptools.maptool.language.I18N;
import net.rptools.maptool.model.*;
import net.rptools.maptool.util.FunctionUtil;
import net.rptools.parser.ParserException;
import net.rptools.parser.VariableModifiers;
import net.rptools.parser.VariableResolver;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

public class MapToolVariableResolver implements VariableResolver {

  // Logger for this class.
  private static final Logger LOGGER = LogManager.getLogger(MapToolVariableResolver.class);

  /** the only way to make Gson apply strict evaluation to JsonObjects, apparently. see #2396 */
  private static final TypeAdapter<JsonObject> strictGsonObjectAdapter =
      new Gson().getAdapter(JsonObject.class);

  /** The prefix for querying and setting state values . */
  public static final String BAR_PREFIX = "bar.";

  /** The variable name for querying and setting the current round in initiative. */
  public static final String INITIATIVE_ROUND = "init.round";

  /** The variable name for querying and setting the current initiative. */
  public static final String INITIATIVE_CURRENT = "init.current";

  public static final String CAMPAIGN_PANEL = "campaign";
  public static final String GM_PANEL = "gm";

  /** The prefix for querying and setting state values . */
  public static final String STATE_PREFIX = "state.";

  /** The variable name for querying and setting token halos. */
  public static final String TOKEN_HALO = "token.halo";

  /** The variable name for querying and setting token name */
  private static final String TOKEN_NAME = "token.name";

  /** The variable name for querying and setting token the gm name */
  private static final String TOKEN_GMNAME = "token.gm_name";

  /** The variable name for querying and setting token name */
  private static final String TOKEN_LABEL = "token.label";

  /** The variable name for querying and setting the initiative of the current token. */
  public static final String TOKEN_INITIATIVE = "token.init";

  /** The variable name for querying and setting the initiative of the current token. */
  public static final String TOKEN_INITIATIVE_HOLD = "token.initHold";

  /** The variable name for querying and setting token visible state */
  private static final String TOKEN_VISIBLE = "token.visible";

  private static final Map<String, Object> CONSTANTS =
      Map.of(
          "true",
          BigDecimal.ONE,
          "false",
          BigDecimal.ZERO,
          "json.null",
          JsonNull.INSTANCE,
          "json.true",
          new JsonPrimitive(true),
          "json.false",
          new JsonPrimitive(false),
          "panel.campaign",
          CAMPAIGN_PANEL,
          "panel.gm",
          GM_PANEL);
  private final Map<String, Object> variables = new CaseInsensitiveHashMap<>();

  private Token tokenInContext;

  private boolean autoPrompt;

  public MapToolVariableResolver(Token tokenInContext) {
    this.tokenInContext = tokenInContext;
    autoPrompt = true;
    // Set the default macro.args to "" so that it is always present.
    try {
      this.setVariable("macro.args", "");
      this.setVariable("macro.catchAbort", BigDecimal.ZERO);
      this.setVariable("macro.catchAssert", BigDecimal.ZERO);
      this.setVariable("macro.args.num", BigDecimal.ZERO);
      this.setVariable(TokenMoveFunctions.ON_TOKEN_MOVE_DENY_VARIABLE, 0);
      this.setVariable(TokenMoveFunctions.ON_TOKEN_MOVE_COUNT_VARIABLE, 1);
      this.setVariable(InitiativeList.ON_INITIATIVE_CHANGE_DENY_VARIABLE, 0);
    } catch (ParserException e) {
      LOGGER.error("Error: Unable to set macro.args to default value <br>" + e.getMessage());
    }

    for (Map.Entry<String, Object> entry : CONSTANTS.entrySet()) {
      try {
        setVariable(entry.getKey(), entry.getValue());
      } catch (ParserException e) {
        LOGGER.error("Error: Unable to set constant " + entry.getKey() + " to " + entry.getValue());
      }
    }
  }

  /**
   * @return A new resolver with the same token in context.
   */
  public MapToolVariableResolver spawn() {
    return new MapToolVariableResolver(tokenInContext);
  }

  /**
   * Looks up a property on the token in context and evaluates it.
   *
   * @param key The property name to look up.
   * @return The evaluate result.
   */
  public @Nonnull Object getEvaluatedTokenProperty(@Nonnull String key) {
    if (tokenInContext == null) {
      return "";
    }

    Object val = tokenInContext.getProperty(key);
    if (val == null) {
      val = tokenInContext.getPropertyDefault(key);
    }
    if (val == null) {
      return "";
    }
    return evaluateProperty(key, val);
  }

  /**
   * Looks up a property default on the token in context and evaluates it.
   *
   * @param key The property name to look up.
   * @return The evaluate result.
   */
  public @Nonnull Object getEvaluatedTokenPropertyDefault(@Nonnull String key) {
    if (tokenInContext == null) {
      return "";
    }

    Object val = tokenInContext.getPropertyDefault(key);
    if (val == null) {
      return "";
    }
    return evaluateProperty(key, val);
  }

  /**
   * Evaluate the provided expression with the resolver
   *
   * @param key the key of the value
   * @param val An expression to evaluate
   * @return The evaluated value
   */
  private @Nonnull Object evaluateProperty(@Nonnull String key, @Nonnull Object val) {
    if (val.toString().trim().startsWith("{")) {
      /*
       * The normal Gson evaluator was too lenient in identifying JSON objects, so we had to move
       * that lower (see #1560). But we would really like to avoid the performance cost of
       * attempting to parse anything that actually is a proper JSON, so let's try a stricter
       * evaluation process here first (see #2396).
       */
      try {
        try (JsonReader reader = new JsonReader(new StringReader(val.toString()))) {
          JsonObject result = strictGsonObjectAdapter.read(reader);
          // in case of a situation like {"a": 1}{"b": 2}, the above would have stopped at the first
          // complete object.  This next line will throw an exception on finding another top-level
          // object, allowing us to move on with other evaluation.
          reader.hasNext();
          if (result.isJsonObject()) {
            return result;
          }
        }
      } catch (IOException e) {
        // deliberately ignored - continue parsing
      }
    }
    // try to convert it to a JSON array. Fixes #2057.
    if (val.toString().trim().startsWith("[")) {
      JsonElement json = JSONMacroFunctions.getInstance().asJsonElement(val.toString());
      if (json.isJsonArray()) {
        return json;
      }
    }
    try {
      LOGGER.debug(
          "Evaluating property: '{}' for token {} ({})----------------------------------------------------------------------------------",
          key,
          tokenInContext.getName(),
          tokenInContext.getId());
      val = MapTool.getParser().parseLine(this, val.toString(), null);
    } catch (ParserException pe) {
      LOGGER.debug("Ignoring Parse Exception, continuing to evaluate {}", key);
      val = val.toString();
    }
    if (val == null) {
      return "";
    }
    // Finally we try convert it to a JSON object. Fixes #1560.
    if (val.toString().trim().startsWith("{")) {
      JsonElement json = JSONMacroFunctions.getInstance().asJsonElement(val.toString());
      if (json.isJsonObject()) {
        return json;
      }
    }

    return val;
  }

  public void setAutoPrompt(boolean value) {
    autoPrompt = value;
  }

  public boolean getAutoPrompt() {
    return autoPrompt;
  }

  @Override
  public void setVariable(String name, Object value) throws ParserException {
    setVariable(name, VariableModifiers.None, value);
  }

  @Override
  public boolean containsVariable(String name) {
    return containsVariable(name, VariableModifiers.None);
  }

  @Override
  public boolean containsVariable(String name, VariableModifiers mods) {
    // If we don't have the value then we'll prompt for it
    return true;
  }

  /**
   * Gets the token in context.
   *
   * @return the token in context
   */
  public Token getTokenInContext() {
    return tokenInContext;
  }

  @Override
  public Object getVariable(String name) throws ParserException {
    return getVariable(name, VariableModifiers.None);
  }

  @Override
  public Object getVariable(String name, VariableModifiers mods) throws ParserException {

    boolean evaluate = false; // Should we try to evaluate the value.

    // MT Script doesn't have much in the way of types.
    if (name.startsWith(MarkDownFunctions.MARKDOWN_PREFIX)) {
      return new MarkDownFunctions().getMTSTypeLabel(name);
    }

    Object result = null;
    if (tokenInContext != null) {
      if (name.startsWith(STATE_PREFIX)) {
        String stateName = name.substring(STATE_PREFIX.length());
        return TokenStateFunction.getState(tokenInContext, stateName);
      } else if (name.startsWith(BAR_PREFIX)) {
        String barName = name.substring(BAR_PREFIX.length());
        return TokenBarFunction.getValue(getTokenInContext(), barName);
      } else if (name.equals(TOKEN_HALO)) {
        // We don't want this evaluated as the # format is more useful to us then the
        // evaluated
        // format.
        return TokenHaloFunctions.getHalo(tokenInContext).toString();
      } else if (name.equals(TOKEN_NAME)) {
        // Don't evaluate return value.
        return TokenNameFunction.getName(tokenInContext);
      } else if (name.equals(TOKEN_GMNAME)) {
        // Don't evaluate return value.
        return TokenGMNameFunction.getGMName(tokenInContext);
      } else if (name.equals(TOKEN_LABEL)) {
        // Don't evaluate return value.
        return TokenLabelFunction.getLabel(tokenInContext);
      } else if (name.equals(TOKEN_VISIBLE)) {
        // Don't evaluate return value.
        return TokenVisibleFunction.getVisible(tokenInContext);
      } else if (name.equals(TOKEN_INITIATIVE)) {
        return TokenInitFunction.getInitiative(tokenInContext);
      } else if (name.equals(TOKEN_INITIATIVE_HOLD)) {
        return TokenInitHoldFunction.getInitiativeHold(tokenInContext);
      } // endif

      if (this.validTokenProperty(name, tokenInContext)) {
        result = getEvaluatedTokenProperty(name);
      } else {
        // If the token has no property of that name check to see if there s a defaulted
        // value for the property for the token type.
        List<TokenProperty> propertyList =
            MapTool.getCampaign()
                .getCampaignProperties()
                .getTokenPropertyList(tokenInContext.getPropertyType());
        if (propertyList != null) {
          for (TokenProperty property : propertyList) {
            if (name.equalsIgnoreCase(property.getName())) {
              result = property.getDefaultValue();
              evaluate = true;
              break;
            }
          }
        }
      }
    } else {
      if (name.equals(INITIATIVE_CURRENT)) {
        if (!MapTool.getFrame().getInitiativePanel().hasGMPermission())
          throw new ParserException(I18N.getText("lineParser.onlyGMCanGet", INITIATIVE_CURRENT));
        return CurrentInitiativeFunction.getCurrentInitiative();
      } else if (name.equals(INITIATIVE_ROUND)) {
        return InitiativeRoundFunction.getInitiativeRound();
      } // endif
    }

    // Default
    if (result == null) {
      result = variables.get(name);
    }

    // Prompt
    if ((result == null && autoPrompt) || mods == VariableModifiers.Prompt) {
      String DialogTitle = I18N.getText("lineParser.dialogTitleNoToken");
      if (tokenInContext != null
          && !StringUtil.isEmpty(tokenInContext.getGMName())
          && MapTool.getPlayer().isGM()) {
        DialogTitle = I18N.getText("lineParser.dialogTitle", tokenInContext.getGMName());
      }
      if (tokenInContext != null
          && (StringUtil.isEmpty(tokenInContext.getGMName()) || !MapTool.getPlayer().isGM())) {
        DialogTitle = I18N.getText("lineParser.dialogTitle", tokenInContext.getName());
      }
      result =
          JOptionPane.showInputDialog(
              MapTool.getFrame(),
              I18N.getText("lineParser.dialogValueFor", name),
              DialogTitle,
              JOptionPane.QUESTION_MESSAGE,
              null,
              null,
              result != null ? result.toString() : "0");
      evaluate = true;
    }
    if (result == null) {
      throw new ParserException(I18N.getText("lineParser.unresolvedValue", name));
    }

    Object value;

    if (result instanceof JsonArray
        || result instanceof JsonObject
        || result instanceof JsonNull
        || (result instanceof JsonPrimitive primitive && primitive.isBoolean())) {
      value = result;
    } else if (result instanceof BigDecimal) {
      value = result;
    } else {

      // First we try convert it to a JSON object.
      if (result.toString().trim().startsWith("[") || result.toString().trim().startsWith("{")) {
        JsonElement json = JSONMacroFunctions.getInstance().asJsonElement(result.toString());
        if (json.isJsonArray() || json.isJsonObject()) {
          return json;
        }
      }

      if (evaluate) {
        // Try parse the value if we can not parse it then just return it as a string.
        try {
          value = MapTool.getParser().parseLine(spawn(), result.toString(), null);
        } catch (Exception e) {
          value = result.toString();
        }
      } else {
        value = result.toString();
      }

      // Attempt to convert to a number ...
      try {
        value = new BigDecimal((String) value);
      } catch (Exception e) {
        // Ignore, use previous value of "value"
      }
    }
    return value;
  }

  @Override
  public Set<String> getVariables() {
    return Collections.unmodifiableSet(variables.keySet());
  }

  protected void updateTokenProperty(Token token, String varname, String value) {
    // this logic allows unit tests to execute MT script that changes token properties
    // there should be no other context where we have no server of any kind
    MapTool.serverCommand().setTokenProperty(tokenInContext, varname, value);
  }

  @Override
  public void setVariable(String varname, VariableModifiers modifiers, Object value)
      throws ParserException {

    if (CONSTANTS.containsKey(varname.toLowerCase(Locale.ROOT))
        && variables.containsKey(varname)) { // allow to be set first time
      throw new ParserException(I18N.getText("lineParser.cantAssignToConstant", varname));
    }

    if (tokenInContext != null && validTokenProperty(varname, tokenInContext)) {
      updateTokenProperty(tokenInContext, varname, value.toString());
    }

    if (tokenInContext == null && isTokenSpecificVariable(varname)) {
      throw new ParserException(I18N.getText("lineParser.noTokenToSet", varname));
    }

    // Check to see if it is a token state.
    if (varname.startsWith(STATE_PREFIX)) {
      String stateName = varname.substring(STATE_PREFIX.length());
      TokenStateFunction.setState(tokenInContext, stateName, value);
      return;
    } else if (varname.startsWith(BAR_PREFIX)) {
      String barName = varname.substring(BAR_PREFIX.length());
      TokenBarFunction.setValue(tokenInContext, barName, value);
      return;
    } else if (varname.equals(TOKEN_HALO)) {
      TokenHaloFunctions.setHalo(tokenInContext, value);
      return;
    } else if (varname.equals(TOKEN_NAME)) {
      if (value.toString().equals("")) {
        throw new ParserException(I18N.getText("lineParser.emptyTokenName"));
      }
      TokenNameFunction.setName(tokenInContext.getZone(), tokenInContext, value.toString());
      return;
    } else if (varname.equals(TOKEN_GMNAME)) {
      TokenGMNameFunction.setGMName(tokenInContext, value.toString());
      return;
    } else if (varname.equals(TOKEN_LABEL)) {
      TokenLabelFunction.setLabel(tokenInContext, value.toString());
      return;
    } else if (varname.endsWith(TOKEN_VISIBLE)) {
      TokenVisibleFunction.setVisible(tokenInContext, value.toString());
      return;
    } else if (varname.equals(TOKEN_INITIATIVE)) {
      TokenInitFunction.setInitiative(tokenInContext, value.toString());
      return;
    } else if (varname.equals(TOKEN_INITIATIVE_HOLD)) {
      boolean set = FunctionUtil.getBooleanValue(value);
      TokenInitHoldFunction.setInitiativeHold(tokenInContext, set);
      return;
    } else if (varname.equals(INITIATIVE_CURRENT)) {
      if (!MapTool.getFrame().getInitiativePanel().hasGMPermission())
        throw new ParserException(I18N.getText("lineParser.onlyGMCanSet", INITIATIVE_CURRENT));
      CurrentInitiativeFunction.setCurrentInitiative(value);
      return;
    } else if (varname.equals(INITIATIVE_ROUND)) {
      if (!MapTool.getFrame().getInitiativePanel().hasGMPermission())
        throw new ParserException(I18N.getText("lineParser.onlyGMCanSet", INITIATIVE_ROUND));
      InitiativeRoundFunction.setInitiativeRound(value);
      return;
    }
    variables.put(varname, value);
  }

  /**
   * Checks to see if the specified variable name refers to a value that is stored on the token in
   * context.
   *
   * @param varname The name of the variable to check.
   * @return <code>true</code> if setting the variable requires a token in context.
   */
  private static boolean isTokenSpecificVariable(String varname) {
    return varname.startsWith(STATE_PREFIX)
        || varname.startsWith(BAR_PREFIX)
        || varname.equals(TOKEN_HALO)
        || varname.equals(TOKEN_NAME)
        || varname.equals(TOKEN_GMNAME)
        || varname.equals(TOKEN_LABEL)
        || varname.endsWith(TOKEN_VISIBLE)
        || varname.equals(TOKEN_INITIATIVE)
        || varname.equals(TOKEN_INITIATIVE_HOLD);
  }

  /**
   * Checks to see if the specified property is valid for the token.
   *
   * @param prop The name of the property to check.
   * @param token The token to check.
   * @return <code>true</code> if the property is valid for the token.
   */
  private boolean validTokenProperty(String prop, Token token) {
    for (TokenProperty tp : MapTool.getCampaign().getTokenPropertyList(token.getPropertyType())) {
      if (tp.getName().equalsIgnoreCase(prop)) {
        return true;
      }
    }

    return false;
  }

  /**
   * Sets the token that is in context for this variable resolver. You will only ever need to call
   * this method if you want to change the in context token mid macro.
   *
   * @param token The new token in context.
   */
  public void setTokenIncontext(Token token) {
    tokenInContext = token;
  }
}
