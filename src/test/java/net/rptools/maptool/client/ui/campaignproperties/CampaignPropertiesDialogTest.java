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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Container;
import java.io.File;
import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.FutureTask;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JEditorPane;
import javax.swing.JRadioButton;
import javax.swing.JTabbedPane;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import net.rptools.maptool.client.AppConstants;
import net.rptools.maptool.client.swing.table.*;
import net.rptools.maptool.language.I18N;
import net.rptools.maptool.model.Campaign;
import net.rptools.maptool.model.TokenProperty;
import net.rptools.maptool.model.permissions.Permissions;
import org.fife.ui.rtextarea.RTextArea;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

public class CampaignPropertiesDialogTest {
  @BeforeAll
  public static void register() {
    com.jidesoft.utils.Lm.verifyLicense(
        "Trevor Croft", "rptools", "5MfIVe:WXJBDrToeLWPhMv3kI2s3VFo");
  }

  @Test
  public void importPredefinedButton() throws InterruptedException, InvocationTargetException {
    SwingUtilities.invokeAndWait(
        () -> {
          CampaignPropertiesDialog cpd = new CampaignPropertiesDialog();

          JButton button = cpd.getImportPredefinedButton();

          assertEquals(
              button.getText(), I18N.getText("CampaignPropertiesDialog.button.importPredefined"));
        });
  }

  @Test
  public void predefinedPropertiesComboBox_noFiles()
      throws InterruptedException, InvocationTargetException {
    SwingUtilities.invokeAndWait(
        () -> {
          CampaignPropertiesDialog cpd =
              new CampaignPropertiesDialog() {
                @Override
                protected File[] getPredefinedPropertyFiles(File propertyDir) {
                  return null;
                }
              };

          JComboBox<String> comboBox = cpd.getPredefinedPropertiesComboBox();

          assertEquals(comboBox.getModel().getSize(), 0);
        });
  }

  @Test
  public void predefinedPropertiesComboBox_twoFiles()
      throws InterruptedException, InvocationTargetException {
    SwingUtilities.invokeAndWait(
        () -> {
          String one = new String("a" + AppConstants.CAMPAIGN_PROPERTIES_FILE_EXTENSION);
          String two = new String("b" + AppConstants.CAMPAIGN_PROPERTIES_FILE_EXTENSION);

          CampaignPropertiesDialog cpd =
              new CampaignPropertiesDialog() {
                @Override
                protected File[] getPredefinedPropertyFiles(File propertyDir) {
                  return new File[] {new File(one), new File(two)};
                }
              };

          JComboBox<String> comboBox = cpd.getPredefinedPropertiesComboBox();

          assertEquals(comboBox.getModel().getSize(), 2);
          assertEquals(comboBox.getModel().getElementAt(0), "a");
          assertEquals(comboBox.getModel().getElementAt(1), "b");
        });
  }

  @Test
  void switchesViewsAndKeepsUnsavedEditsAcrossTypes() throws Exception {
    SwingUtilities.invokeAndWait(
        () -> {
          var campaign = sampleCampaign();
          var panel = new TokenPropertiesManagementPanel();
          panel.copyCampaignToUI(campaign.getCampaignProperties());
          var table = panel.getTokenPropertiesTable();
          panel.getTokenTypeList().setSelectedValue("Basic", true);
          assertTrue(table.editCellAt(0, 0));
          ((JTextField) table.getEditorComponent()).setText("EditedMorale");
          modeButton(panel, "textModeButton").doClick(0);
          var text = findComponent(panel, RTextArea.class);
          assertTrue(text.getText().contains("EditedMorale"));
          text.setText(text.getText().replace("Corruption", "Corruption:5"));
          text.append("FactionReputation\nSpirit:2\n");
          assertTrue(panel.hasPendingDefinitionEdits(campaign));

          panel.getTokenTypeList().setSelectedValue("Other", true);
          assertEquals("Luck\n", text.getText());
          text.append("Resolve:3\n");
          modeButton(panel, "tableModeButton").doClick(0);
          assertEquals("Resolve", table.getValueAt(1, 0));
          panel.getTokenTypeList().setSelectedValue("Basic", true);
          assertEquals(4, table.getRowCount());
          assertEquals("5", table.getValueAt(1, 3));
          assertEquals("FactionReputation", table.getValueAt(2, 0));
          assertEquals("Spirit", table.getValueAt(3, 0));
          assertEquals("Morale", campaign.getTokenTypeMap().get("Basic").getFirst().getName());
          assertEquals(2, campaign.getTokenTypeMap().get("Basic").size());

          panel.copyUIToCampaign(campaign);
          table.setValueAt("StillInDraft", 0, 0);
          assertEquals(
              "EditedMorale", campaign.getTokenTypeMap().get("Basic").getFirst().getName());
        });
  }

  @Test
  void invalidTextBlocksSwitchAndAcceptWithoutTouchingCampaign() throws Exception {
    SwingUtilities.invokeAndWait(
        () -> {
          var campaign = sampleCampaign();
          var dialog = new CampaignPropertiesDialog();
          dialog.setCampaign(campaign);
          var panel = findComponent(dialog, TokenPropertiesManagementPanel.class);
          panel.getTokenTypeList().setSelectedValue("Basic", true);
          modeButton(panel, "textModeButton").doClick(0);
          var text = findComponent(panel, RTextArea.class);
          String invalid = text.getText() + "mORale\n";
          text.setText(invalid);
          modeButton(panel, "tableModeButton").doClick(0);
          assertTrue(modeButton(panel, "textModeButton").isSelected());
          panel.getTokenTypeList().setSelectedValue("Other", true);
          assertEquals("Basic", panel.getTokenTypeList().getSelectedValue());

          var tabs = (JTabbedPane) SwingUtilities.getAncestorOfClass(JTabbedPane.class, panel);
          tabs.setSelectedIndex(1);
          ((net.rptools.maptool.client.swing.GenericDialog)
                  SwingUtilities.getWindowAncestor(dialog))
              .getOKButton()
              .doClick(0);
          assertEquals(dialog.getComponent("propertiesPanel"), tabs.getSelectedComponent());
          assertEquals(invalid, text.getText());
          assertEquals(2, panel.getTokenPropertiesTable().getRowCount());
          assertEquals(2, campaign.getTokenTypeMap().get("Basic").size());
        });
  }

  @Test
  void invalidCellStaysActiveUntilCorrected() throws Exception {
    SwingUtilities.invokeAndWait(
        () -> {
          var panel = new TokenPropertiesManagementPanel();
          panel.copyCampaignToUI(sampleCampaign().getCampaignProperties());
          panel.getTokenTypeList().setSelectedValue("Basic", true);
          var table = panel.getTokenPropertiesTable();
          assertTrue(table.editCellAt(0, 0));
          var field = (JTextField) table.getEditorComponent();
          field.setText("cORRuption");
          modeButton(panel, "textModeButton").doClick(0);
          assertTrue(table.isEditing());
          assertTrue(modeButton(panel, "tableModeButton").isSelected());
          assertEquals("Morale", table.getValueAt(0, 0));

          field.setText("Reputation");
          modeButton(panel, "textModeButton").doClick(0);
          assertFalse(table.isEditing());
          assertTrue(modeButton(panel, "textModeButton").isSelected());
          assertEquals("Reputation\nCorruption\n", findComponent(panel, RTextArea.class).getText());
        });
  }

  @Test
  void duplicateNameShowsFeedbackAboveTableAndEscapeRestoresName() throws Exception {
    SwingUtilities.invokeAndWait(
        () -> {
          var panel = new TokenPropertiesManagementPanel();
          panel.copyCampaignToUI(sampleCampaign().getCampaignProperties());
          panel.getTokenTypeList().setSelectedValue("Basic", true);
          var table = panel.getTokenPropertiesTable();
          assertTrue(table.editCellAt(0, 0));
          var field = (JTextField) table.getEditorComponent();
          field.setText("corruption");
          field.postActionEvent();

          var card = panel.getTableScrollPane().getParent();
          var layout = (java.awt.BorderLayout) card.getLayout();
          var error = (javax.swing.JLabel) layout.getLayoutComponent(java.awt.BorderLayout.NORTH);
          assertTrue(error.isVisible());
          assertTrue(error.getText().contains("corruption"));
          assertTrue(table.isEditing());

          var escape = javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_ESCAPE, 0);
          var actionKey =
              table
                  .getInputMap(javax.swing.JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
                  .get(escape);
          table
              .getActionMap()
              .get(actionKey)
              .actionPerformed(
                  new java.awt.event.ActionEvent(
                      table, java.awt.event.ActionEvent.ACTION_PERFORMED, ""));
          assertFalse(table.isEditing());
          assertFalse(error.isVisible());
          assertEquals("Morale", table.getValueAt(0, 0));
        });
  }

  @Test
  void statSheetPermissionsRoundTripThroughTableTextAndCampaignDto() throws Exception {
    SwingUtilities.invokeAndWait(
        () -> {
          var campaign = sampleCampaign();
          campaign
              .getTokenPropertyList("Basic")
              .get(1)
              .setStatSheetViewPermission(Permissions.ALLIED);
          var panel = new TokenPropertiesManagementPanel();
          panel.copyCampaignToUI(campaign.getCampaignProperties());
          panel.getTokenTypeList().setSelectedValue("Basic", true);
          var table = panel.getTokenPropertiesTable();
          int statSheetColumn = TokenPropertiesTableModel.STAT_SHEET;
          assertEquals(7, table.getColumnCount());
          assertEquals(Permissions.class, table.getColumnClass(statSheetColumn));
          assertTrue(table.isCellEditable(1, statSheetColumn));

          var permissions =
              List.of(
                  Permissions.NONE,
                  Permissions.GM,
                  Permissions.OWNER,
                  Permissions.ALLIED,
                  Permissions.ALL,
                  Permissions.OWNER_ONLY,
                  Permissions.ALLIED_ONLY,
                  Permissions.OWNER_ALLIED_ONLY,
                  Permissions.OPPONENT_ONLY);
          for (var permission : permissions) {
            assertTrue(table.editCellAt(0, statSheetColumn));
            var dropdown = (JComboBox<?>) table.getEditorComponent();
            assertTrue(dropdown.isEnabled());
            assertEquals(permissions.size(), dropdown.getItemCount());
            for (int index = 0; index < permissions.size(); index++) {
              assertEquals(permissions.get(index), dropdown.getItemAt(index));
            }
            dropdown.setSelectedItem(permission);
            assertTrue(table.getCellEditor().stopCellEditing());

            modeButton(panel, "textModeButton").doClick(0);
            var addedName = "RoundTrip" + permission.ordinal();
            findComponent(panel, RTextArea.class).append(addedName + "\n");
            modeButton(panel, "tableModeButton").doClick(0);
            assertEquals(addedName, table.getValueAt(table.getRowCount() - 1, 0));
            assertEquals(permission, table.getValueAt(0, statSheetColumn));

            var saved = new Campaign();
            panel.copyUIToCampaign(saved);
            var definitions = saved.getTokenPropertyList("Basic");
            assertEquals(
                permission,
                TokenProperty.fromDto(definitions.get(0).toDto()).getStatSheetViewPermission());
            assertEquals(Permissions.ALLIED, definitions.get(1).getStatSheetViewPermission());
          }
        });
  }

  @Test
  void panelReloadPreservesSelectionAndOtherTabEdits() throws Exception {
    SwingUtilities.invokeAndWait(
        () -> {
          var campaign = sampleCampaign();
          var dialog = new CampaignPropertiesDialog();
          dialog.setCampaign(campaign);
          var lights = (JEditorPane) dialog.getComponent("lightPanel");
          lights.setText("Pending light edit");
          var panel = findComponent(dialog, TokenPropertiesManagementPanel.class);
          panel.getTokenTypeList().setSelectedValue("Other", true);
          modeButton(panel, "textModeButton").doClick(0);
          var text = findComponent(panel, RTextArea.class);
          text.append("DiscardedByReload\n");

          campaign.getTokenTypeMap().get("Other").add(new TokenProperty("Reloaded"));
          panel.copyCampaignToUI(campaign.getCampaignProperties());
          assertEquals("Other", panel.getTokenTypeList().getSelectedValue());
          assertEquals("Luck\nReloaded\n", text.getText());
          assertEquals("Pending light edit", lights.getText());
          assertFalse(panel.hasPendingDefinitionEdits(campaign));
        });
  }

  @Test
  void duplicateOwnsItsDefinitions() throws Exception {
    var setup =
        new FutureTask<>(
            () -> {
              var panel = new TokenPropertiesManagementPanel();
              panel.copyCampaignToUI(sampleCampaign().getCampaignProperties());
              panel.getTokenTypeList().setSelectedValue("Basic", true);
              panel.getTypeDuplicateButton().doClick(0);
              return panel;
            });
    SwingUtilities.invokeAndWait(setup);
    var panel = setup.get();
    SwingUtilities.invokeAndWait(
        () -> {
          assertEquals("Basic@", panel.getTokenTypeList().getSelectedValue());
          panel.getTokenPropertiesTable().setValueAt("DuplicateOnly", 0, 0);
          panel.getTokenTypeList().setSelectedValue("Basic", true);
          assertEquals("Morale", panel.getTokenPropertiesTable().getValueAt(0, 0));
        });
  }

  @Test
  void switchingAnUnchangedLegacyDuplicateListPreservesIt() throws Exception {
    SwingUtilities.invokeAndWait(
        () -> {
          var campaign = sampleCampaign();
          campaign.getTokenTypeMap().get("Basic").add(new TokenProperty("morale"));
          var panel = new TokenPropertiesManagementPanel();
          panel.copyCampaignToUI(campaign.getCampaignProperties());
          panel.getTokenTypeList().setSelectedValue("Basic", true);
          modeButton(panel, "textModeButton").doClick(0);
          assertTrue(panel.finishEditing());
          modeButton(panel, "tableModeButton").doClick(0);
          assertEquals(3, panel.getTokenPropertiesTable().getRowCount());
        });
  }

  private static Campaign sampleCampaign() {
    var campaign = new Campaign();
    campaign
        .getTokenTypeMap()
        .put(
            "Basic",
            new ArrayList<>(List.of(new TokenProperty("Morale"), new TokenProperty("Corruption"))));
    campaign.getTokenTypeMap().put("Other", new ArrayList<>(List.of(new TokenProperty("Luck"))));
    campaign.setDefaultTokenPropertyType("Basic");
    return campaign;
  }

  private static JRadioButton modeButton(TokenPropertiesManagementPanel panel, String name) {
    return (JRadioButton) panel.getComponent(name);
  }

  private static <T> T findComponent(Container container, Class<T> type) {
    T component = findDescendant(container, type);
    assertNotNull(component);
    return component;
  }

  private static <T> T findDescendant(Container container, Class<T> type) {
    for (var child : container.getComponents()) {
      if (type.isInstance(child)) {
        return type.cast(child);
      }
      if (child instanceof Container nested) {
        T component = findDescendant(nested, type);
        if (component != null) {
          return component;
        }
      }
    }
    return null;
  }
}
