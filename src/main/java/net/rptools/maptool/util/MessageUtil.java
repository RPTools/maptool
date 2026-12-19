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

import static org.apache.commons.text.StringEscapeUtils.escapeHtml4;

import java.awt.Color;
import javax.swing.UIManager;
import net.rptools.lib.MD5Key;
import net.rptools.maptool.client.AppPreferences;
import net.rptools.maptool.client.MapTool;
import net.rptools.maptool.client.ui.theme.ThemeSupport;
import net.rptools.maptool.client.ui.theme.ThemeSupport.ThemeColor;
import net.rptools.maptool.language.I18N;
import net.rptools.maptool.model.GUID;
import net.rptools.maptool.model.Token;
import net.rptools.maptool.model.Zone;

public class MessageUtil {

  public static String getMessageCss() {
    if (ThemeSupport.shouldUseThemeColorsForChat()) {
      var gray = ThemeSupport.getThemeColorHexString(ThemeColor.GREY);
      var purple = ThemeSupport.getThemeColorHexString(ThemeColor.PURPLE);
      var blue = ThemeSupport.getThemeColorHexString(ThemeColor.BLUE);
      return ".emit { font-weight: bold; font-style: italic }"
          .concat(".ava-msg td { padding: 0px }")
          .concat(".ava-msg .avatar { width: 40px; text-align: center }")
          .concat(
              ".ava-msg .message { padding-left: 5px; margin-right: 5px; border-left: 3px "
                  + "solid ")
          .concat(gray)
          .concat("}")
          .concat(".emote .message { border-left-color: ")
          .concat(purple)
          .concat(" }")
          .concat(".say .prefix, .say .trusted-prefix { font-weight: bold }")
          .concat(".self { font-style: italic }")
          .concat(".system { color: ")
          .concat(blue)
          .concat("; font-style: italic }")
          .concat(".whisper { color: ")
          .concat(blue)
          .concat(" }");
    } else {
      return """
          .emit { font-weight: bold; font-style: italic }
          .ava-msg td { padding: 0px }
          .ava-msg .avatar { width: 40px; text-align: center }
          .ava-msg .message { padding-left: 5px; margin-right: 5px; border-left: 3px solid silver }
          .emote .message { border-left-color: #7AC07A }
          .say .prefix, .say .trusted-prefix { font-weight: bold }
          .self { font-style: italic }
          .system { color: blue; font-style: italic }
          .whisper { color: blue }
          """;
    }
  }

  private static String escapeHtml(String text) {
    // escapeHtml4 does not replace apostrophes so we do that
    return escapeHtml4(text).replace("'", "&apos;");
  }

  public static String getFormattedEmit(String msg) {
    return String.format("<div class='emit'>%s</div>", msg);
  }

  public static String getFormattedEmote(String msg, Token token) {
    String identity =
        token == null ? MapTool.getClient().getImpersonation().getIdentity() : token.getName();
    msg = applyChatColor(identity + " ", msg, "");

    return String.format("<div class='emote'>%s</div>", getAvatarMessage(msg, token, identity));
  }

  public static String getFormattedEmotePossessive(String msg, Token token) {
    String identity =
        token == null ? MapTool.getClient().getImpersonation().getIdentity() : token.getName();
    identity += identity.endsWith("s") ? "' " : "'s ";
    msg = applyChatColor(identity, msg, "");

    return String.format("<div class='emote'>%s</div>", getAvatarMessage(msg, token, identity));
  }

  public static String getFormattedSay(
      String msg, Token token, boolean isTrusted, String macroName, String macroSource) {
    String identity =
        token == null ? MapTool.getClient().getImpersonation().getIdentity() : token.getName();
    msg =
        String.format(
            "%s %s",
            getPrefix(identity + ":", isTrusted, macroName, macroSource),
            applyChatColor("", msg, ""));

    return String.format("<div class='say'>%s</div>", getAvatarMessage(msg, token, identity));
  }

  public static String getFormattedOoc(String msg) {
    return String.format(
        "<div class='ooc'>%s: %s</div>",
        escapeHtml(MapTool.getPlayer().getName()), applyChatColor("(( ", msg, " ))"));
  }

  public static String getFormattedSelf(String msg) {
    return String.format("<div class='self'>%s</div>", msg);
  }

  public static String getFormattedSystemMsg(String msg) {
    return String.format("<div class='system'>%s</div>", msg);
  }

  public static String getFormattedToGmRecipient(
      String msg, String sender, boolean isTrusted, String macroName, String macroSource) {
    return String.format(
        "<div class='to-gm'>%s %s</div>",
        getPrefix(I18N.getText("togm.saysToGM", sender), isTrusted, macroName, macroSource), msg);
  }

  public static String getFormattedToGmSender(String msg) {
    return String.format("<div class='to-gm'>%s</div>", I18N.getText("togm.self", msg));
  }

  public static String getFormattedWhisperRecipient(String msg, String sender) {
    return String.format(
        "<div class='whisper'>%s</div>", I18N.getText("whisper.string", escapeHtml(sender), msg));
  }

  public static String getFormattedWhisperSender(String msg, String recipients) {
    return String.format(
        "<div class='whisper'>%s</div>",
        I18N.getText("whisper.you.string", escapeHtml(recipients), msg));
  }

  private static String getAvatarMessage(String msg, Token token, String identity) {
    StringBuilder sb = new StringBuilder();

    sb.append("<table class='ava-msg'><tr valign='top'>");

    if (AppPreferences.showAvatarInChat.get()) {
      if (token == null && MapTool.getClient().getImpersonation().isImpersonating()) {
        GUID guid = MapTool.getClient().getImpersonation().getIdentityGUID();
        // With no map open there is no token to take the avatar from.
        Zone zone = MapTool.getClient().getCurrentZone();
        if (zone == null) {
          token = null;
        } else if (guid != null) {
          token = zone.getToken(guid);
        } else {
          token = zone.getTokenByName(identity);
        }
      }
      sb.append("<td class='avatar'>");
      if (token != null) {
        MD5Key imageId = token.getPortraitImage();
        if (imageId == null) {
          imageId = token.getImageAssetId();
        }
        sb.append("<img src=\"asset://").append(imageId).append("-40\" >");
      }
      sb.append("</td>");
    }

    sb.append("<td class='message'>").append(msg).append("</td></tr></table>");

    return sb.toString();
  }

  private static String getPrefix(
      String prefixStr, boolean isTrusted, String macroName, String macroSource) {
    StringBuilder sb = new StringBuilder();

    if (isTrusted && macroName != null && !MapTool.getPlayer().isGM()) {
      sb.append("<span class='trusted-prefix' title='").append(escapeHtml(macroName));
      if (macroSource != null && !macroSource.isEmpty()) {
        sb.append("@").append(escapeHtml(macroSource));
      }
      sb.append("'>");
    } else {
      sb.append("<span class='prefix'>");
    }

    sb.append(escapeHtml(prefixStr)).append("</span>");

    return sb.toString();
  }

  public static String getChatColorHex() {
    if (MapTool.getFrame() == null || MapTool.getFrame().getCommandPanel() == null) {
      return "";
    }

    Color color = MapTool.getFrame().getCommandPanel().getTextColorWell().getColor();
    if (color == null) {
      return "";
    }
    return String.format("#%06X", color.getRGB() & 0x00FFFFFF);
  }

  public static String getDefaultBackgroundHex() {
    var color = UIManager.getColor("Panel.background");
    return String.format("#%06X", color.getRGB() & 0x00FFFFFF);
  }

  public static String getDefaultForegroundHex() {
    var color = UIManager.getColor("Panel.foreground");
    return String.format("#%06X", color.getRGB() & 0x00FFFFFF);
  }

  private static String applyChatColor(String prefixText, String str, String postfixText) {
    var combined = String.format("%s%s%s", escapeHtml(prefixText), str, escapeHtml(postfixText));
    var color = getChatColorHex();
    if (color.isEmpty()) {
      return combined;
    }
    return String.format("<span style='color:%s'>%s</span>", color, combined);
  }
}
