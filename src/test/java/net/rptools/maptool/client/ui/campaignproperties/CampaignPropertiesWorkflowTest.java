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
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.awt.EventQueue;
import java.awt.Rectangle;
import java.awt.Toolkit;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
import net.rptools.maptool.model.AssetManager;
import net.rptools.maptool.model.Campaign;
import net.rptools.maptool.model.CampaignProperties;
import net.rptools.maptool.model.TokenProperty;
import net.rptools.maptool.model.sheet.stats.StatSheetLocation;
import net.rptools.maptool.model.sheet.stats.StatSheetProperties;
import net.rptools.maptool.util.PersistenceUtil;
import org.fife.ui.rtextarea.RTextArea;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class CampaignPropertiesWorkflowTest {
  @TempDir Path tempDir;

  @BeforeAll
  static void register() {
    CampaignPropertiesDialogTest.register();
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void partialImportKeepsUnrelatedTypesAfterOk(boolean predefined) throws Exception {
    var file = tempDir.resolve("partial.mtprops").toFile();
    var loaded = partialProperties();
    loaded.setRemoteRepositoryList(List.of("https://imported.example/"));
    SwingUtilities.invokeAndWait(
        () -> {
          var campaign = campaign();
          campaign.getRemoteRepositoryList().add("https://existing.example/");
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
            window(dialog).getOKButton().doClick(0);
            assertEquals(GenericDialog.AFFIRM, window(dialog).getDialogResult());
            assertEquals(Set.of("Basic", "Other", "Imported"), campaign.getTokenTypeMap().keySet());
            assertEquals("Luck", campaign.getTokenPropertyList("Other").getFirst().getName());
            assertEquals(
                List.of("https://imported.example/", "https://existing.example/"),
                campaign.getRemoteRepositoryList());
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
