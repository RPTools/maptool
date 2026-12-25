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
package net.rptools.maptool.client.ui.campaignproperties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import net.rptools.maptool.model.CampaignProperties;
import net.rptools.maptool.model.TokenProperty;
import net.rptools.maptool.model.TokenPropertyDefinitions;
import net.rptools.maptool.model.permissions.Permissions;
import org.junit.jupiter.api.Test;

class TokenPropertyTextCodecTest {
  @Test
  void readsShorthandInOrderWithOpaqueDefaults() {
    var result =
        TokenPropertyTextCodec.parse(
            "Morale:0\r\n\r\n*@Corruption (Cor):[r:json.set('{}', 'str', '(x:y)')]\r\n#FactionReputation:\n---");
    assertTrue(result.errors().isEmpty());
    assertEquals(
        List.of("Morale", "Corruption", "FactionReputation", "---"),
        result.properties().stream().map(TokenProperty::getName).toList());
    var corruption = result.properties().get(1);
    assertEquals(Permissions.OWNER, corruption.getStatSheetViewPermission());
    assertEquals("Cor", corruption.getShortName());
    assertEquals("[r:json.set('{}', 'str', '(x:y)')]", corruption.getDefaultValue());
    assertEquals("", result.properties().get(2).getDefaultValue());
    assertNull(result.properties().getLast().getDefaultValue());
  }

  @Test
  void formatsBasicAndRichDefinitionsLosslesslyAlongsideShorthand() {
    var campaign = new CampaignProperties();
    campaign.initDefaultProperties();
    var basic = campaign.getTokenPropertyList(campaign.getDefaultTokenPropertyType());
    assertTrue(TokenPropertyTextCodec.format(basic).startsWith("!{"));
    assertRoundTrip(basic);
    var rich = new TokenProperty("!{曲:(折)");
    rich.setShortName("A (B: C)");
    rich.setDisplayName("Rich property");
    rich.setEditorViewPermission(Permissions.GM);
    rich.setEditorEditPermission(Permissions.GM);
    rich.setStatSheetViewPermission(Permissions.OPPONENT_ONLY);
    rich.setDefaultValue(" [r: 1 + 2]\r\n[x: (y)] ");
    var plain = new TokenProperty("Morale");
    plain.setDefaultValue("0");
    assertTrue(TokenPropertyTextCodec.format(List.of(rich, plain)).endsWith("\nMorale:0\n"));
    assertRoundTrip(List.of(rich, plain));
    assertRoundTrip(
        TokenPropertyTextCodec.parse("EmptyShort ():\nEmptyDefault:\nNoDefault\n").properties());
  }

  @Test
  void reportsLineNumbersAndRejectsWholeInvalidBatch() {
    var result =
        TokenPropertyTextCodec.parse(
            "Morale\n\n@:0\nmorale\nStatus (S) trailing\n!{missing\nOther");
    assertTrue(result.properties().isEmpty());
    assertEquals(
        List.of(3, 4, 5, 6),
        result.errors().stream().map(TokenPropertyTextCodec.Diagnostic::line).toList());
    assertEquals("campaignPropertiesText.error.duplicate", result.errors().get(1).messageKey());
    assertEquals(1, result.errors().get(1).arguments()[1]);
  }

  @Test
  void rejectsMissingOrUnknownJsonPermissions() {
    var result =
        TokenPropertyTextCodec.parse(
            "!{\"name\":\"Morale\",\"statSheetViewPermission\":\"NONE\","
                + "\"editorViewPermission\":\"OWNER\",\"editorEditPermission\":\"UNKNOWN\"}\n"
                + "!{\"name\":\"Corruption\"}");
    assertTrue(result.properties().isEmpty());
    assertEquals(
        List.of(
            "campaignPropertiesText.error.permission", "campaignPropertiesText.error.permission"),
        result.errors().stream().map(TokenPropertyTextCodec.Diagnostic::messageKey).toList());
  }

  @Test
  void blankInputRepresentsAnEmptyList() {
    var result = TokenPropertyTextCodec.parse(" \r\n\t");
    assertTrue(result.properties().isEmpty());
    assertTrue(result.errors().isEmpty());
  }

  private static void assertRoundTrip(List<TokenProperty> properties) {
    var parsed = TokenPropertyTextCodec.parse(TokenPropertyTextCodec.format(properties));
    assertTrue(parsed.errors().isEmpty());
    assertTrue(TokenPropertyDefinitions.sameDefinitions(properties, parsed.properties()));
  }
}
