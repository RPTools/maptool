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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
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
  void rejectsNonstandardJsonAndDuplicateFieldNames() {
    String permissions =
        "\"statSheetViewPermission\":\"NONE\",\"editorViewPermission\":\"OWNER\","
            + "\"editorEditPermission\":\"OWNER\"";
    for (String invalid :
        List.of(
            "!{\"name\":\"First\"," + permissions + "} trailing",
            "!{\"name\":\"First\"," + permissions + "} {}",
            "!{'name':'First'," + permissions + "}",
            "!{\"name\":\"First\",\"name\":\"Last\"," + permissions + "}",
            "!{\"name\":\"First\",\"editor_view_permission\":\"GM\"," + permissions + "}")) {
      var result = TokenPropertyTextCodec.parse(invalid);
      assertTrue(result.properties().isEmpty(), invalid);
      assertEquals("campaignPropertiesText.error.json", result.errors().getFirst().messageKey());
    }
  }

  @Test
  void acceptsBalancedNestedShortNamesAndKeepsDefaultsOpaque() {
    var result = TokenPropertyTextCodec.parse("@Status (A (B)): [r: (1 + 2)]\n");
    assertTrue(result.errors().isEmpty());
    var property = result.properties().getFirst();
    assertEquals("A (B)", property.getShortName());
    assertEquals(" [r: (1 + 2)]", property.getDefaultValue());
    assertEquals(
        "@Status (A (B)): [r: (1 + 2)]\n", TokenPropertyTextCodec.format(result.properties()));
    assertTrue(TokenPropertyTextCodec.parse("Status (A (B)\n").properties().isEmpty());
  }

  @Test
  void rejectsNewEditorPermissionsThatTheTableCannotAuthor() {
    var property = new TokenProperty("Secret");
    property.setEditorViewPermission(Permissions.GM);
    property.setEditorEditPermission(Permissions.OWNER);
    var result = TokenPropertyTextCodec.parse(TokenPropertyTextCodec.format(List.of(property)));
    assertTrue(result.properties().isEmpty());
    assertEquals(
        "campaignPropertiesText.error.editorPermission", result.errors().getFirst().messageKey());
  }

  @Test
  void tableAndTextAgreeOnPlayerEditPermission() {
    var property = new TokenProperty("Secret");
    var model = new TokenPropertiesTableModel();
    model.setPropertyTypeMap(Map.of("Basic", List.of(property)));
    model.setPropertyType("Basic");
    model.setValueAt(false, 0, 4);
    assertFalse(model.isCellEditable(0, 5));
    assertEquals(Permissions.GM, property.getEditorEditPermission());
    assertRoundTrip(List.of(property));

    model.setValueAt(true, 0, 4);
    model.setValueAt(true, 0, 5);
    assertEquals(Permissions.OWNER, property.getEditorEditPermission());
    assertRoundTrip(List.of(property));
  }

  @Test
  void extendedEditorPermissionsSurviveUnrelatedTextEditsAndRenames() {
    var property = new TokenProperty("Legacy");
    property.setEditorViewPermission(Permissions.ALL);
    property.setEditorEditPermission(Permissions.GM);
    var renamed = new TokenProperty(property);
    renamed.setName("RenamedLegacy");
    var result =
        TokenPropertyTextCodec.parse(
            TokenPropertyTextCodec.format(List.of(renamed)) + "Morale\n", List.of(property));
    assertTrue(result.errors().isEmpty());
    assertEquals("RenamedLegacy", result.properties().getFirst().getName());
    assertEquals(Permissions.ALL, result.properties().getFirst().getEditorViewPermission());
    assertEquals(Permissions.GM, result.properties().getFirst().getEditorEditPermission());
  }

  @Test
  void preservesExtendedPermissionsAndCapitalizationOnCaseOnlyRename() {
    var legacy = extendedProperty("Legacy");
    var renamed = new TokenProperty(legacy);
    renamed.setName("lEGACY");
    var result =
        TokenPropertyTextCodec.parse(
            TokenPropertyTextCodec.format(List.of(renamed)), List.of(legacy));
    assertTrue(result.errors().isEmpty());
    assertEquals(renamed.toDto(), result.properties().getFirst().toDto());

    renamed.setDefaultValue("updated");
    result =
        TokenPropertyTextCodec.parse(
            TokenPropertyTextCodec.format(List.of(renamed)), List.of(legacy));
    assertTrue(result.errors().isEmpty());
    assertEquals(renamed.toDto(), result.properties().getFirst().toDto());
  }

  @Test
  void caseOnlyRenameCannotTransferExtendedPermissionsToAnUnrelatedProperty() {
    var legacy = extendedProperty("Legacy");
    var renamed = new TokenProperty("legacy");
    var copy = new TokenProperty(legacy);
    copy.setName("Other");
    assertLegacyPermissionRejected(List.of(renamed, copy), List.of(legacy));
  }

  @Test
  void caseOnlyRenameAcceptsSupportedPermissionChangesAndRejectsUnsupportedChanges() {
    var legacy = extendedProperty("Legacy");
    var renamed = new TokenProperty("legacy");
    var result =
        TokenPropertyTextCodec.parse(
            TokenPropertyTextCodec.format(List.of(renamed)), List.of(legacy));
    assertTrue(result.errors().isEmpty());
    assertEquals(renamed.toDto(), result.properties().getFirst().toDto());

    renamed.setEditorViewPermission(Permissions.ALL);
    assertLegacyPermissionRejected(List.of(renamed), List.of(legacy));
  }

  @Test
  void rejectsExtendedPermissionsWhenTheOriginalNameIsAmbiguousIgnoringCase() {
    var legacy = extendedProperty("Legacy");
    var existing = List.of(legacy, new TokenProperty("legacy"));
    assertLegacyPermissionRejected(List.of(legacy), existing);

    var renamed = new TokenProperty(legacy);
    renamed.setName("Other");
    assertLegacyPermissionRejected(List.of(renamed), existing);
  }

  private static TokenProperty extendedProperty(String name) {
    var property = new TokenProperty(name);
    property.setEditorViewPermission(Permissions.ALL);
    property.setEditorEditPermission(Permissions.GM);
    return property;
  }

  @Test
  void rejectsCopyAmbiguousRenameAndUnrelatedUseOfLegacyPermissions() {
    var legacy = new TokenProperty("Legacy");
    legacy.setEditorViewPermission(Permissions.ALL);
    legacy.setEditorEditPermission(Permissions.GM);
    legacy.setDefaultValue("original");
    var renamed = new TokenProperty(legacy);
    renamed.setName("Renamed");
    var other = new TokenProperty(legacy);
    other.setName("Other");

    assertLegacyPermissionRejected(List.of(legacy, renamed), List.of(legacy));
    assertLegacyPermissionRejected(List.of(renamed, other), List.of(legacy));
    assertLegacyPermissionRejected(List.of(renamed), List.of(legacy, other));
    renamed.setDefaultValue("different");
    assertLegacyPermissionRejected(List.of(renamed), List.of(legacy));
  }

  private static void assertLegacyPermissionRejected(
      List<TokenProperty> draft, List<TokenProperty> existing) {
    var result = TokenPropertyTextCodec.parse(TokenPropertyTextCodec.format(draft), existing);
    assertTrue(result.properties().isEmpty());
    assertEquals(
        "campaignPropertiesText.error.editorPermission", result.errors().getFirst().messageKey());
  }

  @Test
  void preservesLegacyEditorPermissionsWhenApplyingAnUnrelatedTextEdit() {
    var property = new TokenProperty("Legacy");
    property.setEditorViewPermission(Permissions.ALL);
    property.setEditorEditPermission(Permissions.GM);
    var existing = List.of(property);
    var result =
        TokenPropertyTextCodec.parse(
            TokenPropertyTextCodec.format(existing) + "Morale\n", existing);
    assertTrue(result.errors().isEmpty());
    assertTrue(
        TokenPropertyDefinitions.sameDefinitions(existing, result.properties().subList(0, 1)));

    var changed = new TokenProperty(property);
    changed.setEditorEditPermission(Permissions.OWNER);
    var invalid =
        TokenPropertyTextCodec.parse(TokenPropertyTextCodec.format(List.of(changed)), existing);
    assertTrue(invalid.properties().isEmpty());
    assertEquals(
        "campaignPropertiesText.error.editorPermission", invalid.errors().getFirst().messageKey());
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
