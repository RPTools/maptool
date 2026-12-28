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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.awt.Color;
import java.awt.EventQueue;
import java.awt.Rectangle;
import java.awt.Toolkit;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipFile;
import javax.swing.JComboBox;
import javax.swing.JEditorPane;
import javax.swing.JFileChooser;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import javax.swing.SwingUtilities;
import net.rptools.maptool.client.AppConstants;
import net.rptools.maptool.client.MapTool;
import net.rptools.maptool.client.swing.ButtonKind;
import net.rptools.maptool.client.swing.GenericDialog;
import net.rptools.maptool.client.ui.MapToolFrame;
import net.rptools.maptool.client.ui.token.ColorDotTokenOverlay;
import net.rptools.maptool.client.ui.token.DrawnBarTokenOverlay;
import net.rptools.maptool.model.AssetManager;
import net.rptools.maptool.model.Campaign;
import net.rptools.maptool.model.CampaignProperties;
import net.rptools.maptool.model.LookupTable;
import net.rptools.maptool.model.Token;
import net.rptools.maptool.model.TokenProperty;
import net.rptools.maptool.model.Zone;
import net.rptools.maptool.model.sheet.stats.StatSheetLocation;
import net.rptools.maptool.model.sheet.stats.StatSheetProperties;
import net.rptools.maptool.util.PersistenceUtil;
import org.fife.ui.rtextarea.RTextArea;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

class CampaignPropertiesWorkflowTest {
  @TempDir Path tempDir;

  @BeforeAll
  static void register() {
    CampaignPropertiesDialogTest.register();
  }

  @ParameterizedTest
  @CsvSource({"false,false", "true,false", "false,true", "true,true"})
  void partialImportKeepsUnrelatedTypesAfterOk(boolean predefined, boolean pending)
      throws Exception {
    var file = tempDir.resolve("partial.mtprops").toFile();
    var loaded = partialProperties();
    loaded.setRemoteRepositoryList(List.of("https://imported.example/"));
    SwingUtilities.invokeAndWait(
        () -> {
          var campaign = campaign();
          campaign.getRemoteRepositoryList().add("https://existing.example/");
          var before = campaign.getCampaignProperties().toDto();
          var importedTable = new LookupTable();
          importedTable.setName("Treasure");
          loaded.getLookupTableMap().put("Treasure", importedTable);
          var frame = mock(MapToolFrame.class);
          var chooser = mock(JFileChooser.class);
          when(frame.getLoadPropsFileChooser()).thenReturn(chooser);
          when(chooser.showOpenDialog(frame)).thenReturn(JFileChooser.APPROVE_OPTION);
          when(chooser.getSelectedFile()).thenReturn(file);
          var dialog = new CampaignPropertiesDialog();
          dialog.setCampaign(campaign);

          try (var mapTool = mockStatic(MapTool.class);
              var persistence = mockStatic(PersistenceUtil.class);
              var assets = mockStatic(AssetManager.class)) {
            mapTool.when(MapTool::getFrame).thenReturn(frame);
            mapTool.when(MapTool::getCampaign).thenReturn(campaign);
            if (pending) {
              var panel = panel(dialog);
              ((JRadioButton) panel.getComponent("textModeButton")).doClick(0);
              findEditor(panel).append("PendingMorale:3\n");
              dialog.getNewServerTextField().setText("https://pending.example/");
              dialog.getButton("addRepoButton").doClick(0);
              mapTool
                  .when(() -> MapTool.confirm("campaignPropertiesText.confirmImport"))
                  .thenReturn(true);
            }
            if (predefined) {
              dialog.getPredefinedPropertiesComboBox().addItem("partial");
              dialog.getPredefinedPropertiesComboBox().setSelectedItem("partial");
              var packaged = new File(AppConstants.CAMPAIGN_PROPERTIES_DIR, file.getName());
              persistence
                  .when(() -> PersistenceUtil.loadCampaignProperties(packaged))
                  .thenReturn(loaded);
              dialog.getImportPredefinedButton().doClick(0);
            } else {
              persistence
                  .when(() -> PersistenceUtil.loadCampaignProperties(file))
                  .thenReturn(loaded);
              window(dialog).getButton(ButtonKind.IMPORT).doClick(0);
            }

            drainEdt();
            assertEquals(before, campaign.getCampaignProperties().toDto());
            window(dialog).getOKButton().doClick(0);
            assertTrue(campaign.getLookupTableMap().containsKey("Treasure"));
            assertEquals(GenericDialog.AFFIRM, window(dialog).getDialogResult());
            assertEquals(Set.of("Basic", "Other", "Imported"), campaign.getTokenTypeMap().keySet());
            assertEquals("Luck", campaign.getTokenPropertyList("Other").getFirst().getName());
            if (pending) {
              assertEquals(
                  "PendingMorale", campaign.getTokenPropertyList("Basic").getLast().getName());
            }
            assertEquals(
                pending
                    ? List.of(
                        "https://imported.example/",
                        "https://existing.example/",
                        "https://pending.example/")
                    : List.of("https://imported.example/", "https://existing.example/"),
                campaign.getRemoteRepositoryList());
          } finally {
            window(dialog).dispose();
          }
        });
  }

  @ParameterizedTest
  @CsvSource({"false,false", "true,false", "true,true"})
  void importProtectsOtherTabDraftsUntilAccepted(boolean confirm, boolean accept) throws Exception {
    var file = tempDir.resolve("partial.mtprops").toFile();
    SwingUtilities.invokeAndWait(
        () -> {
          var campaign = campaign();
          var before = campaign.getCampaignProperties().toDto();
          var dialog = new CampaignPropertiesDialog();
          dialog.setCampaign(campaign);
          var light = (JEditorPane) dialog.getComponent("lightPanel");
          light.setText("PendingLights\nTorch: 20");
          var frame = mock(MapToolFrame.class);
          var chooser = mock(JFileChooser.class);
          when(frame.getLoadPropsFileChooser()).thenReturn(chooser);
          when(chooser.showOpenDialog(frame)).thenReturn(JFileChooser.APPROVE_OPTION);
          when(chooser.getSelectedFile()).thenReturn(file);
          try (var mapTool = mockStatic(MapTool.class);
              var persistence = mockStatic(PersistenceUtil.class);
              var assets = mockStatic(AssetManager.class)) {
            mapTool.when(MapTool::getFrame).thenReturn(frame);
            mapTool
                .when(() -> MapTool.confirm("campaignPropertiesText.confirmImport"))
                .thenReturn(confirm);
            persistence
                .when(() -> PersistenceUtil.loadCampaignProperties(file))
                .thenReturn(partialProperties());
            window(dialog).getButton(ButtonKind.IMPORT).doClick(0);
            drainEdt();
            mapTool.verify(() -> MapTool.confirm("campaignPropertiesText.confirmImport"));
            assertEquals(before, campaign.getCampaignProperties().toDto());
            assertTrue(light.getText().contains("PendingLights"));
            assertEquals(confirm ? 3 : 2, panel(dialog).getTokenTypeList().getModel().getSize());
            if (accept) {
              window(dialog).getOKButton().doClick(0);
              assertTrue(campaign.getTokenTypeMap().containsKey("Imported"));
              assertTrue(
                  campaign.getCampaignProperties().toDto().containsLightSources("PendingLights"));
            } else {
              window(dialog).getCancelButton().doClick(0);
              assertEquals(before, campaign.getCampaignProperties().toDto());
            }
          } finally {
            window(dialog).dispose();
          }
        });
  }

  @ParameterizedTest
  @CsvSource({"draft.mtprops,false", "draft.json,true", "missing/draft.json,false"})
  void exportWritesDraftWithoutCommittingIt(String name, boolean accept) throws Exception {
    var file = tempDir.resolve(name).toFile();
    SwingUtilities.invokeAndWait(
        () -> {
          var campaign = campaign();
          var before = campaign.getCampaignProperties().toDto();
          var dialog = new CampaignPropertiesDialog();
          dialog.setCampaign(campaign);
          var table = panel(dialog).getTokenPropertiesTable();
          table.setValueAt("DraftMorale", 0, 0);
          var frame = mock(MapToolFrame.class);
          var chooser = mock(JFileChooser.class);
          when(frame.getSaveCampaignPropsFileChooser()).thenReturn(chooser);
          when(chooser.showSaveDialog(frame)).thenReturn(JFileChooser.APPROVE_OPTION);
          when(chooser.getSelectedFile()).thenReturn(file);
          try (var mapTool = mockStatic(MapTool.class);
              var assets = mockStatic(AssetManager.class)) {
            mapTool.when(MapTool::getFrame).thenReturn(frame);
            mapTool.when(MapTool::getCampaign).thenReturn(campaign);
            mapTool.when(MapTool::getVersion).thenReturn("1.18.9");
            window(dialog).getButton(ButtonKind.EXPORT).doClick(0);
            assertEquals(before, campaign.getCampaignProperties().toDto());
            assertEquals("DraftMorale", table.getValueAt(0, 0));
            if (name.startsWith("missing/")) {
              assertFalse(file.exists());
              mapTool.verify(
                  () ->
                      MapTool.showError(eq("Could not save properties: "), any(IOException.class)));
            }
            if (accept) {
              window(dialog).getOKButton().doClick(0);
              assertEquals(
                  "DraftMorale", campaign.getTokenPropertyList("Basic").getFirst().getName());
            } else {
              window(dialog).getCancelButton().doClick(0);
              assertEquals(before, campaign.getCampaignProperties().toDto());
            }
          } finally {
            window(dialog).dispose();
          }
        });
    if (name.endsWith(".mtprops")) {
      // Inspect the actual archive without requiring the launcher's XStream module opens.
      try (var archive = new ZipFile(file)) {
        var content = archive.getEntry("content.xml");
        assertNotNull(content);
        try (var in = archive.getInputStream(content)) {
          assertTrue(new String(in.readAllBytes(), StandardCharsets.UTF_8).contains("DraftMorale"));
        }
      }
    } else if (accept) {
      assertTrue(Files.readString(file.toPath()).contains("DraftMorale"));
    }
  }

  @Test
  void archiveWriterReceivesIsolatedDefinitionsOverlaysAndLookupEntries() throws Exception {
    var file = tempDir.resolve("detached.mtprops").toFile();
    SwingUtilities.invokeAndWait(
        () -> {
          var campaign = campaign();
          var loot = new LookupTable();
          loot.setName("Loot");
          loot.setMetadata("metadata");
          loot.addEntry(1, 1, "Gold", null).setPicked(true);
          campaign.getLookupTableMap().put("Loot", loot);
          var state = new ColorDotTokenOverlay("Marked", Color.RED, null);
          campaign.getTokenStatesMap().put("Marked", state);
          var bar = new DrawnBarTokenOverlay("Health", Color.GREEN, 4);
          campaign.getTokenBarsMap().put("Health", bar);
          var before = campaign.getCampaignProperties().toDto();
          var dialog = new CampaignPropertiesDialog();
          dialog.setCampaign(campaign);
          var frame = mock(MapToolFrame.class);
          var chooser = mock(JFileChooser.class);
          when(frame.getSaveCampaignPropsFileChooser()).thenReturn(chooser);
          when(chooser.showSaveDialog(frame)).thenReturn(JFileChooser.APPROVE_OPTION);
          when(chooser.getSelectedFile()).thenReturn(file);
          try (var mapTool = mockStatic(MapTool.class);
              var persistence = mockStatic(PersistenceUtil.class)) {
            mapTool.when(MapTool::getFrame).thenReturn(frame);
            window(dialog).getButton(ButtonKind.EXPORT).doClick(0);
            var captor = ArgumentCaptor.forClass(Campaign.class);
            persistence.verify(
                () -> PersistenceUtil.saveCampaignProperties(captor.capture(), eq(file)));
            var snapshot = captor.getValue();
            assertNotSame(campaign, snapshot);
            assertNotSame(
                campaign.getTokenPropertyList("Basic").getFirst(),
                snapshot.getTokenPropertyList("Basic").getFirst());
            assertNotSame(state, snapshot.getTokenStatesMap().get("Marked"));
            assertNotSame(bar, snapshot.getTokenBarsMap().get("Health"));
            var copy = snapshot.getLookupTableMap().get("Loot");
            assertNotSame(loot, copy);
            assertEquals("metadata", copy.getMetadata());
            var entry = copy.getEntryList().getFirst();
            assertTrue(entry.getPicked());
            entry.setValue("Silver");
            assertEquals("Gold", loot.getEntryList().getFirst().getValue());
            assertEquals(before, campaign.getCampaignProperties().toDto());
          } finally {
            window(dialog).dispose();
          }
        });
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void invalidLightsLeaveValidDraftAndCampaignUntouched(boolean export) throws Exception {
    var target = tempDir.resolve("invalid.mtprops").toFile();
    SwingUtilities.invokeAndWait(
        () -> {
          var campaign = campaign();
          var dialog = new CampaignPropertiesDialog();
          dialog.setCampaign(campaign);
          var panel = panel(dialog);
          var frame = mock(MapToolFrame.class);
          var chooser = mock(JFileChooser.class);
          when(frame.getSaveCampaignPropsFileChooser()).thenReturn(chooser);
          when(chooser.showSaveDialog(frame)).thenReturn(JFileChooser.APPROVE_OPTION);
          when(chooser.getSelectedFile()).thenReturn(target);
          try (var mapTool = mockStatic(MapTool.class);
              var assets = mockStatic(AssetManager.class)) {
            mapTool.when(MapTool::getFrame).thenReturn(frame);
            mapTool.when(MapTool::getCampaign).thenReturn(campaign);
            ((JRadioButton) panel.getComponent("textModeButton")).doClick(0);
            var textScroll = (JPanel) panel.getComponent("propertyViews");
            var editor = findEditor(textScroll);
            editor.append("PendingMorale:3\n");
            ((JEditorPane) dialog.getComponent("lightPanel")).setText("Category\nTorch: nope");
            var before = campaign.getCampaignProperties().toDto();

            if (export) {
              window(dialog).getButton(ButtonKind.EXPORT).doClick(0);
            } else {
              window(dialog).getRootPane().getDefaultButton().doClick(0);
            }

            assertEquals(before, campaign.getCampaignProperties().toDto());
            assertEquals("PendingMorale", panel.getTokenPropertiesTable().getValueAt(1, 0));
            assertTrue(editor.getText().contains("PendingMorale:3"));
            assertFalse(target.exists());
            mapTool.verify(() -> MapTool.showError("msg.error.mtprops.light.definition"));
            assertEquals(GenericDialog.DENY, window(dialog).getDialogResult());
            ((JEditorPane) dialog.getComponent("lightPanel")).setText("Category\nTorch: 20");
            window(dialog).getOKButton().doClick(0);
            assertEquals(GenericDialog.AFFIRM, window(dialog).getDialogResult());
            assertEquals("PendingMorale", campaign.getTokenPropertyList("Basic").get(1).getName());
          } finally {
            window(dialog).dispose();
          }
        });
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void decliningImportPreservesPendingPanelMetadata(boolean statSheet) throws Exception {
    var file = tempDir.resolve("partial.mtprops").toFile();
    SwingUtilities.invokeAndWait(
        () -> {
          var campaign = campaign();
          var dialog = new CampaignPropertiesDialog();
          dialog.setCampaign(campaign);
          var panel = panel(dialog);
          var frame = mock(MapToolFrame.class);
          var chooser = mock(JFileChooser.class);
          when(frame.getLoadPropsFileChooser()).thenReturn(chooser);
          when(chooser.showOpenDialog(frame)).thenReturn(JFileChooser.APPROVE_OPTION);
          when(chooser.getSelectedFile()).thenReturn(file);
          var sheet = new StatSheetProperties("custom.sheet", StatSheetLocation.TOP_RIGHT);
          if (statSheet) {
            updateDraftStatSheet(panel, "Basic", sheet);
          } else {
            panel.getTokenTypeList().setSelectedValue("Other", true);
            panel.getTypeSetAsDefault().doClick(0);
          }
          var before = campaign.getCampaignProperties().toDto();

          try (var mapTool = mockStatic(MapTool.class);
              var persistence = mockStatic(PersistenceUtil.class)) {
            mapTool.when(MapTool::getFrame).thenReturn(frame);
            persistence
                .when(() -> PersistenceUtil.loadCampaignProperties(file))
                .thenReturn(partialProperties());
            window(dialog).getButton(ButtonKind.IMPORT).doClick(0);
            drainEdt();
            mapTool.verify(() -> MapTool.confirm("campaignPropertiesText.confirmImport"));
            assertEquals(before, campaign.getCampaignProperties().toDto());
            var snapshot = new Campaign();
            panel.copyUIToCampaign(snapshot);
            if (statSheet) {
              assertEquals(sheet, snapshot.getTokenTypeDefaultSheetId("Basic"));
            } else {
              assertEquals("Other", snapshot.getCampaignProperties().getDefaultTokenPropertyType());
            }
          } finally {
            window(dialog).dispose();
          }
        });
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void cancellingExportPreservesDraftWithoutApplyingIt(boolean atOverwrite) throws Exception {
    var file = Files.writeString(tempDir.resolve("existing.mtprops"), "sentinel").toFile();
    SwingUtilities.invokeAndWait(
        () -> {
          var campaign = campaign();
          var dialog = new CampaignPropertiesDialog();
          dialog.setCampaign(campaign);
          var panel = panel(dialog);
          panel.getTokenPropertiesTable().setValueAt("DraftMorale", 0, 0);
          var before = campaign.getCampaignProperties().toDto();
          var frame = mock(MapToolFrame.class);
          var chooser = mock(JFileChooser.class);
          when(frame.getSaveCampaignPropsFileChooser()).thenReturn(chooser);
          when(chooser.showSaveDialog(frame))
              .thenReturn(atOverwrite ? JFileChooser.APPROVE_OPTION : JFileChooser.CANCEL_OPTION);
          when(chooser.getSelectedFile()).thenReturn(file);
          try (var mapTool = mockStatic(MapTool.class)) {
            mapTool.when(MapTool::getFrame).thenReturn(frame);
            window(dialog).getButton(ButtonKind.EXPORT).doClick(0);
            if (atOverwrite) {
              mapTool.verify(() -> MapTool.confirm("Overwrite existing file?"));
            }
            assertEquals(before, campaign.getCampaignProperties().toDto());
            assertEquals("DraftMorale", panel.getTokenPropertiesTable().getValueAt(0, 0));
          } finally {
            window(dialog).dispose();
          }
        });
    assertEquals("sentinel", Files.readString(file.toPath()));
  }

  @Test
  void footerWrapsAtNarrowWidthsAndReturnsToOneRow() throws Exception {
    SwingUtilities.invokeAndWait(
        () -> {
          var dialog = new CampaignPropertiesDialog();
          var window = window(dialog);
          try {
            var content = window.getContentPane();
            var footer = window.getButtonPanel();
            var buttons = footer.getComponents();
            int wideWidth = footer.getPreferredSize().width + 40;
            int narrowWidth = wideWidth / 2;
            for (int width : new int[] {wideWidth, narrowWidth, wideWidth}) {
              content.setSize(width, 500);
              content.doLayout();
              footer.doLayout();
              var bounds = new Rectangle(footer.getSize());
              for (int i = 0; i < buttons.length; i++) {
                assertTrue(bounds.contains(buttons[i].getBounds()));
                for (int j = i + 1; j < buttons.length; j++) {
                  assertFalse(buttons[i].getBounds().intersects(buttons[j].getBounds()));
                }
              }
              double firstCenter = buttons[0].getBounds().getCenterY();
              boolean singleRow =
                  Arrays.stream(buttons)
                      .allMatch(
                          button -> Math.abs(button.getBounds().getCenterY() - firstCenter) <= 1);
              assertEquals(width == wideWidth, singleRow);
            }
          } finally {
            window.dispose();
          }
        });
  }

  @Test
  void repeatedDuplicationKeepsFirstCopiesEdits() throws Exception {
    SwingUtilities.invokeAndWait(
        () -> {
          var panel = new TokenPropertiesManagementPanel();
          panel.copyCampaignToUI(campaign().getCampaignProperties());
          panel.getTypeDuplicateButton().doClick(0);
          drainEdt();
          var first = panel.getTokenTypeList().getSelectedValue();
          panel.getTokenPropertiesTable().setValueAt("FirstCopy", 0, 0);
          panel.getTokenTypeList().setSelectedValue("Basic", true);
          panel.getTypeDuplicateButton().doClick(0);
          drainEdt();
          assertEquals(4, panel.getTokenTypeList().getModel().getSize());
          panel.getTokenTypeList().setSelectedValue(first, true);
          assertEquals("FirstCopy", panel.getTokenPropertiesTable().getValueAt(0, 0));
        });
  }

  @ParameterizedTest
  @CsvSource({"false,Other", "false,oThEr", "true,Other", "true,oThEr"})
  void addAndRenameKeepExistingTypeWhenNameCollides(boolean rename, String name) throws Exception {
    SwingUtilities.invokeAndWait(
        () -> {
          var panel = new TokenPropertiesManagementPanel();
          panel.copyCampaignToUI(campaign().getCampaignProperties());
          try (var options = mockStatic(JOptionPane.class)) {
            if (rename) {
              options
                  .when(
                      () ->
                          JOptionPane.showConfirmDialog(
                              eq(panel),
                              anyString(),
                              anyString(),
                              eq(JOptionPane.OK_CANCEL_OPTION),
                              eq(JOptionPane.WARNING_MESSAGE)))
                  .thenReturn(JOptionPane.OK_OPTION);
              panel.getTokenTypeName().setText(name);
              panel.getTokenTypeName().postActionEvent();
            } else {
              options
                  .when(
                      () ->
                          JOptionPane.showInputDialog(
                              eq(panel),
                              anyString(),
                              anyString(),
                              eq(JOptionPane.PLAIN_MESSAGE),
                              isNull(),
                              isNull(),
                              anyString()))
                  .thenReturn(name);
              panel.getTypeAddButton().doClick(0);
              drainEdt();
            }
            assertEquals("Basic", panel.getTokenTypeList().getSelectedValue());
            panel.getTokenTypeList().setSelectedValue("Other", true);
            assertEquals("Luck", panel.getTokenPropertiesTable().getValueAt(0, 0));
          }
        });
  }

  private enum TypeEdit {
    SINGLE,
    CHAIN,
    BACK_TO_ORIGINAL,
    REUSE_EXISTING,
    REUSE_NEW,
    CASE_ONLY,
    SWAP,
    DELETE_AND_REASSIGN,
    PARTIAL_IMPORT,
    CANCEL
  }

  @ParameterizedTest
  @EnumSource(TypeEdit.class)
  void assignsTokensToTheFinalDraftTypesAcrossZones(TypeEdit edit) throws Exception {
    var file = tempDir.resolve("partial.mtprops").toFile();
    SwingUtilities.invokeAndWait(
        () -> {
          var campaign = new Campaign();
          campaign.putTokenType("Zulu", List.of(new TokenProperty("Morale")));
          campaign.putTokenType("Bravo", List.of(new TokenProperty("Luck")));
          campaign.setDefaultTokenPropertyType(
              edit == TypeEdit.DELETE_AND_REASSIGN ? "Bravo" : "Zulu");
          var sheet = new StatSheetProperties("custom.sheet", StatSheetLocation.TOP_RIGHT);
          campaign.setTokenTypeDefaultSheetId("Zulu", sheet);
          var firstZone = new Zone();
          var secondZone = new Zone();
          campaign.putZone(firstZone);
          campaign.putZone(secondZone);
          var zulu = placeToken(firstZone, "Zulu");
          var bravo = placeToken(secondZone, "Bravo");
          var secondZulu = placeToken(secondZone, "Zulu");
          var before = campaign.getCampaignProperties().toDto();
          var frame = mock(MapToolFrame.class);
          var chooser = mock(JFileChooser.class);
          when(frame.getLoadPropsFileChooser()).thenReturn(chooser);
          when(chooser.showOpenDialog(frame)).thenReturn(JFileChooser.APPROVE_OPTION);
          when(chooser.getSelectedFile()).thenReturn(file);
          var dialog = new CampaignPropertiesDialog();
          dialog.setCampaign(campaign);
          var panel = panel(dialog);
          try (var options = mockStatic(JOptionPane.class);
              var mapTool = mockStatic(MapTool.class);
              var persistence = mockStatic(PersistenceUtil.class);
              var assets = mockStatic(AssetManager.class)) {
            mapTool.when(MapTool::getFrame).thenReturn(frame);
            mapTool
                .when(() -> MapTool.confirm("campaignPropertiesText.confirmImport"))
                .thenReturn(true);
            when(JOptionPane.showConfirmDialog(
                    eq(panel),
                    anyString(),
                    anyString(),
                    eq(JOptionPane.OK_CANCEL_OPTION),
                    eq(JOptionPane.WARNING_MESSAGE)))
                .thenReturn(JOptionPane.OK_OPTION);

            String zuluType = "Alpha";
            String bravoType = "Bravo";
            String defaultType = "Alpha";
            if (edit != TypeEdit.CASE_ONLY && edit != TypeEdit.DELETE_AND_REASSIGN) {
              renameType(panel, "Zulu", "Alpha");
            }
            switch (edit) {
              case SINGLE -> {}
              case CHAIN, CANCEL -> {
                renameType(panel, "Alpha", "Charlie");
                zuluType = defaultType = "Charlie";
              }
              case BACK_TO_ORIGINAL -> {
                renameType(panel, "Alpha", "Zulu");
                zuluType = defaultType = "Zulu";
              }
              case REUSE_EXISTING -> {
                renameType(panel, "Bravo", "Zulu");
                bravoType = "Zulu";
              }
              case REUSE_NEW -> {
                when(JOptionPane.showInputDialog(
                        eq(panel),
                        anyString(),
                        anyString(),
                        eq(JOptionPane.PLAIN_MESSAGE),
                        isNull(),
                        isNull(),
                        anyString()))
                    .thenReturn("Zulu");
                panel.getTypeAddButton().doClick(0);
                drainEdt();
                renameType(panel, "Zulu", "NewType");
              }
              case CASE_ONLY -> {
                renameType(panel, "Zulu", "zULU");
                zuluType = defaultType = "zULU";
              }
              case SWAP -> {
                renameType(panel, "Bravo", "Zulu");
                renameType(panel, "Alpha", "Bravo");
                zuluType = defaultType = "Bravo";
                bravoType = "Zulu";
              }
              case DELETE_AND_REASSIGN -> {
                when(JOptionPane.showConfirmDialog(
                        eq(panel),
                        any(JPanel.class),
                        anyString(),
                        eq(JOptionPane.OK_CANCEL_OPTION)))
                    .thenAnswer(
                        invocation -> {
                          var prompt = invocation.<JPanel>getArgument(1);
                          var destinations = (JComboBox<?>) prompt.getComponent(1);
                          assertEquals("Bravo", destinations.getSelectedItem());
                          return JOptionPane.OK_OPTION;
                        });
                panel.getTokenTypeList().setSelectedValue("Zulu", true);
                panel.getTypeDeleteButton().doClick(0);
                renameType(panel, "Bravo", "Alpha");
                bravoType = "Alpha";
              }
              case PARTIAL_IMPORT -> {
                persistence
                    .when(() -> PersistenceUtil.loadCampaignProperties(file))
                    .thenReturn(partialProperties());
                window(dialog).getButton(ButtonKind.IMPORT).doClick(0);
                drainEdt();
                defaultType = "Imported";
              }
            }

            assertEquals(before, campaign.getCampaignProperties().toDto());
            assertAssigned(campaign, firstZone, zulu, "Zulu", "Morale");
            assertAssigned(campaign, secondZone, secondZulu, "Zulu", "Morale");
            assertAssigned(campaign, secondZone, bravo, "Bravo", "Luck");
            if (edit == TypeEdit.CANCEL) {
              window(dialog).getCancelButton().doClick(0);
              assertEquals(GenericDialog.DENY, window(dialog).getDialogResult());
              assertEquals(before, campaign.getCampaignProperties().toDto());
              assertAssigned(campaign, firstZone, zulu, "Zulu", "Morale");
              assertAssigned(campaign, secondZone, secondZulu, "Zulu", "Morale");
              assertAssigned(campaign, secondZone, bravo, "Bravo", "Luck");
              return;
            }

            window(dialog).getOKButton().doClick(0);
            assertEquals(GenericDialog.AFFIRM, window(dialog).getDialogResult());
            String zuluDefinition = edit == TypeEdit.DELETE_AND_REASSIGN ? "Luck" : "Morale";
            assertAssigned(campaign, firstZone, zulu, zuluType, zuluDefinition);
            assertAssigned(campaign, secondZone, secondZulu, zuluType, zuluDefinition);
            assertAssigned(campaign, secondZone, bravo, bravoType, "Luck");
            assertEquals(
                defaultType, campaign.getCampaignProperties().getDefaultTokenPropertyType());
            if (edit != TypeEdit.DELETE_AND_REASSIGN) {
              assertEquals(sheet, campaign.getTokenTypeDefaultSheetId(zuluType));
            }
          } finally {
            window(dialog).dispose();
          }
        });
  }

  private static Token placeToken(Zone zone, String type) {
    var token = new Token();
    token.setPropertyType(type);
    zone.putToken(token);
    return token;
  }

  private static void renameType(TokenPropertiesManagementPanel panel, String from, String to) {
    panel.getTokenTypeList().setSelectedValue(from, true);
    assertEquals(from, panel.getTokenTypeList().getSelectedValue());
    panel.getTokenTypeName().setText(to);
    panel.getTokenTypeName().postActionEvent();
    assertEquals(to, panel.getTokenTypeList().getSelectedValue());
  }

  private static void assertAssigned(
      Campaign campaign, Zone zone, Token token, String type, String definition) {
    assertEquals(type, zone.getToken(token.getId()).getPropertyType());
    assertEquals(definition, campaign.getTokenPropertyList(type).getFirst().getName());
  }

  private static Campaign campaign() {
    var campaign = new Campaign();
    campaign.putTokenType("Basic", List.of(new TokenProperty("Morale")));
    campaign.putTokenType("Other", List.of(new TokenProperty("Luck")));
    campaign.setDefaultTokenPropertyType("Basic");
    return campaign;
  }

  private static CampaignProperties partialProperties() {
    var properties = new CampaignProperties();
    properties.getTokenTypeMap().put("Imported", List.of(new TokenProperty("Reputation")));
    properties.setDefaultTokenPropertyType("Imported");
    return properties;
  }

  private static TokenPropertiesManagementPanel panel(CampaignPropertiesDialog dialog) {
    return (TokenPropertiesManagementPanel)
        ((JPanel) dialog.getComponent("propertiesPanel")).getComponent(0);
  }

  private static GenericDialog window(CampaignPropertiesDialog dialog) {
    return (GenericDialog) SwingUtilities.getWindowAncestor(dialog);
  }

  private static void drainEdt() {
    var loop = Toolkit.getDefaultToolkit().getSystemEventQueue().createSecondaryLoop();
    EventQueue.invokeLater(loop::exit);
    assertTrue(loop.enter());
  }

  private static RTextArea findEditor(java.awt.Container parent) {
    for (var component : parent.getComponents()) {
      if (component instanceof RTextArea editor) {
        return editor;
      }
      if (component instanceof java.awt.Container nested) {
        var editor = findEditor(nested);
        if (editor != null) {
          return editor;
        }
      }
    }
    return null;
  }

  @SuppressWarnings("unchecked")
  private static void updateDraftStatSheet(
      TokenPropertiesManagementPanel panel, String type, StatSheetProperties sheet) {
    // Exercise the import guard without relying on native focus for the stat-sheet combo box.
    try {
      var field = TokenPropertiesManagementPanel.class.getDeclaredField("tokenTypeStatSheetMap");
      field.setAccessible(true);
      ((Map<String, StatSheetProperties>) field.get(panel)).put(type, sheet);
    } catch (ReflectiveOperationException e) {
      throw new AssertionError(e);
    }
  }
}
