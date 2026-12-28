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
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import com.formdev.flatlaf.intellijthemes.FlatArcIJTheme;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Container;
import java.awt.GraphicsEnvironment;
import java.awt.LayoutManager2;
import java.awt.Rectangle;
import java.io.File;
import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.FutureTask;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JEditorPane;
import javax.swing.JRadioButton;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import net.rptools.maptool.client.AppConstants;
import net.rptools.maptool.client.swing.GenericDialog;
import net.rptools.maptool.client.swing.table.*;
import net.rptools.maptool.language.I18N;
import net.rptools.maptool.model.Campaign;
import net.rptools.maptool.model.TokenProperty;
import net.rptools.maptool.model.permissions.Permissions;
import org.fife.ui.rtextarea.RTextArea;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

public class CampaignPropertiesDialogTest {
  @Test
  void expandableHelpContainsCopyableTextDefinitions() throws Exception {
    var panelTask = new FutureTask<>(TokenPropertiesManagementPanel::new);
    SwingUtilities.invokeAndWait(panelTask);
    var panel = panelTask.get();
    SwingUtilities.invokeAndWait(
        () -> {
          assertFalse(panel.getDescriptionContainer().isVisible());
          panel.getHelpButton().doClick(0);
        });
    var check =
        new FutureTask<>(
            () -> {
              assertTrue(panel.getDescriptionContainer().isVisible());
              var scroll = (JScrollPane) panel.getComponent("textFormatHelpScrollPane");
              var help = (JEditorPane) scroll.getViewport().getView();
              assertFalse(help.isEditable());
              assertTrue(help.isFocusable());
              assertEquals(1, help.getHyperlinkListeners().length);
              assertTrue(
                  help.getText().contains("https://wiki.rptools.info/index.php/Token_Property"));
              assertTrue(
                  help.getText()
                      .contains("https://wiki.rptools.info/index.php/Introduction_to_Properties"));
              var document = help.getDocument();
              var examples =
                  document
                      .getText(0, document.getLength())
                      .lines()
                      .map(String::strip)
                      .filter(line -> line.startsWith("@Defense") || line.startsWith("!{"))
                      .toList();
              var result = TokenPropertyTextCodec.parse(String.join("\n", examples));
              assertTrue(result.errors().isEmpty(), result.errors().toString());
              assertEquals(
                  List.of("Defense", "Journal"),
                  result.properties().stream().map(TokenProperty::getName).toList());
              assertEquals(
                  "First line\nSecond line", result.properties().getLast().getDefaultValue());
              panel.getHelpButton().doClick(0);
              return null;
            });
    SwingUtilities.invokeAndWait(check);
    check.get();
    SwingUtilities.invokeAndWait(() -> assertFalse(panel.getDescriptionContainer().isVisible()));
  }

  @Test
  void expandedHelpKeepsPropertyEditorAndFooterUsable() throws Exception {
    withDisplayableDialog(
        (window, dialog) -> {
          var panel = findComponent(dialog, TokenPropertiesManagementPanel.class);
          SwingUtilities.invokeAndWait(
              () -> {
                window.setModal(false);
                window.setSize(900, 900);
                window.setVisible(true);
                panel.getHelpButton().doClick(0);
              });
          SwingUtilities.invokeAndWait(
              () -> {
                var scroll = (JScrollPane) panel.getComponent("textFormatHelpScrollPane");
                assertTrue(scroll.isShowing());
                assertTrue(scroll.getViewport().getHeight() > 0);
                assertCompleteFirstRow(panel);
                assertTrue(((GenericDialog) window).getButtonPanel().isShowing());
              });
        });
  }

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
  void tableRetainsOneCompleteRowAtDividerLimit() throws Exception {
    var check =
        new FutureTask<Void>(
            () -> {
              var previousLookAndFeel = UIManager.getLookAndFeel();
              try {
                UIManager.setLookAndFeel(new FlatArcIJTheme());
                assertTableLayoutAtDividerLimit();
              } finally {
                UIManager.setLookAndFeel(previousLookAndFeel);
              }
              return null;
            });
    SwingUtilities.invokeAndWait(check);
    check.get();
  }

  private static void assertTableLayoutAtDividerLimit() {
    var panel = new TokenPropertiesManagementPanel();
    panel.copyCampaignToUI(campaignWithEmptyType().getCampaignProperties());
    var split = findComponent(panel, JSplitPane.class);
    var table = panel.getTokenPropertiesTable();
    var scroll = panel.getTableScrollPane();
    panel.setSize(900, 650);
    panel.getTokenTypeList().setSelectedValue("Empty", true);
    layoutTree(panel);
    int emptyLimit = tableDividerLimit(split);
    assertEquals(0, table.getRowCount());
    panel.getTokenTypeList().setSelectedValue("Basic", true);
    layoutTree(panel);
    split.setDividerLocation(tableDividerLimit(split));
    layoutTree(panel);
    assertCompleteFirstRow(panel);
    int tableLimit = tableDividerLimit(split);

    table.setRowHeight(table.getRowHeight() + 40);
    int tallerLimit = tableDividerLimit(split);
    assertTrue(tallerLimit < tableLimit);
    split.setDividerLocation(tallerLimit);
    layoutTree(panel);
    assertCompleteFirstRow(panel);

    assertFalse(scroll.getHorizontalScrollBar().isVisible());
    table.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
    table.getColumnModel().getColumn(0).setPreferredWidth(1200);
    int scrollbarLimit = tableDividerLimit(split);
    assertTrue(scrollbarLimit < tallerLimit);
    split.setDividerLocation(scrollbarLimit);
    layoutTree(panel);
    assertTrue(scroll.getHorizontalScrollBar().isVisible());
    assertCompleteFirstRow(panel);

    modeButton(panel, "textModeButton").doClick(0);
    layoutTree(panel);
    int textLimit = tableDividerLimit(split);
    table.setRowHeight(table.getRowHeight() + 40);
    layoutTree(panel);
    assertEquals(textLimit, tableDividerLimit(split));
    modeButton(panel, "tableModeButton").doClick(0);
    layoutTree(panel);
    assertTrue(tableDividerLimit(split) < tallerLimit);
    panel.getTokenTypeList().setSelectedValue("Empty", true);
    table.setAutoResizeMode(JTable.AUTO_RESIZE_SUBSEQUENT_COLUMNS);
    layoutTree(panel);
    assertEquals(emptyLimit, tableDividerLimit(split));
  }

  private static int tableDividerLimit(JSplitPane split) {
    // The undisplayed geometry fixture has no validate root to clear the form grid's cache.
    var lower = (Container) split.getBottomComponent();
    ((LayoutManager2) lower.getLayout()).invalidateLayout(lower);
    return split.getMaximumDividerLocation();
  }

  private static void assertCompleteFirstRow(TokenPropertiesManagementPanel panel) {
    var table = panel.getTokenPropertiesTable();
    assertTrue(table.getRowCount() > 0);
    var visible = panel.getTableScrollPane().getViewport().getViewRect();
    var row = table.getCellRect(0, 0, true);
    assertTrue(
        visible.y <= row.y && visible.y + visible.height >= row.y + row.height,
        "First row " + row + " must fit vertically in viewport " + visible);
  }

  @Test
  void textEditorAndDiagnosticFitAtDividerLimit() throws Exception {
    SwingUtilities.invokeAndWait(
        () -> {
          var panel = new TokenPropertiesManagementPanel();
          panel.copyCampaignToUI(sampleCampaign().getCampaignProperties());
          panel.getTokenTypeList().setSelectedValue("Basic", true);
          var split = findComponent(panel, JSplitPane.class);
          panel.setSize(900, 650);
          layoutTree(panel);
          int tableLimit = split.getMaximumDividerLocation();
          modeButton(panel, "textModeButton").doClick(0);
          var text = findComponent(panel, RTextArea.class);
          var editor = (JScrollPane) SwingUtilities.getAncestorOfClass(JScrollPane.class, text);
          var card = editor.getParent();
          var layout = (BorderLayout) card.getLayout();
          var tools = layout.getLayoutComponent(BorderLayout.NORTH);
          var diagnostic = (JScrollPane) layout.getLayoutComponent(BorderLayout.SOUTH);
          var errors = (JTextArea) diagnostic.getViewport().getView();
          split.setDividerLocation(split.getMaximumDividerLocation());
          layoutTree(panel);
          assertTextLayout(text, editor, tools, diagnostic);

          String valid = text.getText();
          text.append("Broken (Short:0\n");
          modeButton(panel, "tableModeButton").doClick(0);
          layoutTree(panel);
          assertTrue(modeButton(panel, "textModeButton").isSelected());
          assertTrue(diagnostic.isVisible());
          assertFalse(errors.getText().isBlank());
          assertTextLayout(text, editor, tools, diagnostic);

          split.setDividerLocation(split.getMaximumDividerLocation());
          layoutTree(panel);
          assertTextLayout(text, editor, tools, diagnostic);

          text.setText(valid);
          layoutTree(panel);
          assertFalse(diagnostic.isVisible());
          assertTextLayout(text, editor, tools, diagnostic);
          modeButton(panel, "tableModeButton").doClick(0);
          layoutTree(panel);
          assertTrue(modeButton(panel, "tableModeButton").isSelected());
          assertEquals(tableLimit, split.getMaximumDividerLocation());
        });
  }

  private static void assertTextLayout(
      RTextArea text, JScrollPane editor, Component tools, JScrollPane diagnostic) {
    var card = editor.getParent();
    var insets = text.getInsets();
    assertTrue(
        editor.getViewport().getHeight() - insets.top - insets.bottom
            >= 3 * text.getFontMetrics(text.getFont()).getHeight(),
        "The divider must leave room for three editor rows");
    assertTrue(tools.getY() >= 0);
    assertEquals(tools.getPreferredSize().height, tools.getHeight());
    assertTrue(tools.getY() + tools.getHeight() <= editor.getY());
    assertTrue(editor.getY() + editor.getHeight() <= card.getHeight());
    if (diagnostic.isVisible()) {
      assertTrue(editor.getY() + editor.getHeight() <= diagnostic.getY());
      assertEquals(diagnostic.getPreferredSize().height, diagnostic.getHeight());
      assertTrue(diagnostic.getY() + diagnostic.getHeight() <= card.getHeight());
    }
  }

  @ParameterizedTest(name = "at lower stop: {0}")
  @ValueSource(booleans = {true, false})
  void diagnosticAppearsAtCurrentDividerWithoutFurtherInteraction(boolean atLowerStop)
      throws Exception {
    withDisplayableDialog((window, dialog) -> assertDiagnosticLayout(window, dialog, atLowerStop));
  }

  @ParameterizedTest(name = "add first row: {0}, at lower stop: {1}")
  @CsvSource({"true, true", "false, true", "true, false", "false, false"})
  void populatedTableFitsAfterEmptyTypeTransition(boolean addRow, boolean atLowerStop)
      throws Exception {
    withDisplayableDialog(
        (window, dialog) -> {
          var panel = findComponent(dialog, TokenPropertiesManagementPanel.class);
          var split = findComponent(panel, JSplitPane.class);
          SwingUtilities.invokeAndWait(
              () -> {
                panel.getTokenTypeList().setSelectedValue("Empty", true);
                window.setModal(false);
                window.setSize(900, 780);
                window.setVisible(true);
              });
          SwingUtilities.invokeAndWait(
              () ->
                  split.setDividerLocation(
                      atLowerStop
                          ? split.getMaximumDividerLocation()
                          : (split.getMinimumDividerLocation() + split.getMaximumDividerLocation())
                              / 2));
          var trigger =
              new FutureTask<>(
                  () -> {
                    int initial = split.getUI().getDividerLocation(split);
                    if (atLowerStop) {
                      assertEquals(split.getMaximumDividerLocation(), initial);
                    }
                    assertEquals(0, panel.getTokenPropertiesTable().getRowCount());
                    if (addRow) {
                      panel.getPropertyAddButton().doClick(0);
                    } else {
                      panel.getTokenTypeList().setSelectedValue("Basic", true);
                    }
                    return initial;
                  });
          SwingUtilities.invokeAndWait(trigger);
          int initial = trigger.get();
          // Add runs on the next EDT turn. Let Swing process validation and layout normally.
          SwingUtilities.invokeAndWait(() -> {});
          SwingUtilities.invokeAndWait(() -> {});
          SwingUtilities.invokeAndWait(
              () -> {
                assertEquals(addRow ? 1 : 2, panel.getTokenPropertiesTable().getRowCount());
                int actual = split.getUI().getDividerLocation(split);
                int maximum = split.getMaximumDividerLocation();
                assertTrue(actual <= maximum, "Actual divider " + actual + " exceeds " + maximum);
                if (!atLowerStop) {
                  assertEquals(initial, actual);
                }
                assertCompleteFirstRow(panel);
              });
        });
  }

  @FunctionalInterface
  private interface DialogCheck {
    void run(JDialog window, CampaignPropertiesDialog dialog) throws Exception;
  }

  @Test
  void switchingModesAppliesNewDividerLimitWithoutResizing() throws Exception {
    withDisplayableDialog(
        (window, dialog) -> {
          var panel = findComponent(dialog, TokenPropertiesManagementPanel.class);
          var split = findComponent(panel, JSplitPane.class);
          SwingUtilities.invokeAndWait(
              () -> {
                panel.getTokenTypeList().setSelectedValue("Basic", true);
                window.setModal(false);
                window.setSize(900, 780);
                window.setVisible(true);
              });
          SwingUtilities.invokeAndWait(
              () -> split.setDividerLocation(split.getMaximumDividerLocation()));
          SwingUtilities.invokeAndWait(
              () -> {
                assertEquals(
                    split.getMaximumDividerLocation(), split.getUI().getDividerLocation(split));
                modeButton(panel, "textModeButton").doClick(0);
              });
          SwingUtilities.invokeAndWait(() -> {});
          var textPosition =
              new FutureTask<>(
                  () -> {
                    int actual = split.getUI().getDividerLocation(split);
                    assertTrue(actual <= split.getMaximumDividerLocation());
                    var text = findComponent(panel, RTextArea.class);
                    var editor =
                        (JScrollPane) SwingUtilities.getAncestorOfClass(JScrollPane.class, text);
                    var layout = (BorderLayout) editor.getParent().getLayout();
                    assertTextLayout(
                        text,
                        editor,
                        layout.getLayoutComponent(BorderLayout.NORTH),
                        (JScrollPane) layout.getLayoutComponent(BorderLayout.SOUTH));
                    modeButton(panel, "tableModeButton").doClick(0);
                    return actual;
                  });
          SwingUtilities.invokeAndWait(textPosition);
          int previous = textPosition.get();
          SwingUtilities.invokeAndWait(() -> {});
          SwingUtilities.invokeAndWait(
              () -> {
                assertEquals(previous, split.getUI().getDividerLocation(split));
                assertCompleteFirstRow(panel);
              });
        });
  }

  private static void withDisplayableDialog(DialogCheck check) throws Exception {
    assumeFalse(GraphicsEnvironment.isHeadless(), "Native Swing validation requires a display");
    var getLookAndFeel = new FutureTask<>(UIManager::getLookAndFeel);
    SwingUtilities.invokeAndWait(getLookAndFeel);
    var previousLookAndFeel = getLookAndFeel.get();
    try {
      var createDialog =
          new FutureTask<>(
              () -> {
                UIManager.setLookAndFeel(new FlatArcIJTheme());
                var dialog = new CampaignPropertiesDialog();
                dialog.setCampaign(campaignWithEmptyType());
                return dialog;
              });
      SwingUtilities.invokeAndWait(createDialog);
      var dialog = createDialog.get();
      var window = (JDialog) SwingUtilities.getWindowAncestor(dialog);
      try {
        check.run(window, dialog);
      } finally {
        SwingUtilities.invokeAndWait(window::dispose);
      }
    } finally {
      var restoreLookAndFeel =
          new FutureTask<Void>(
              () -> {
                UIManager.setLookAndFeel(previousLookAndFeel);
                return null;
              });
      SwingUtilities.invokeAndWait(restoreLookAndFeel);
      restoreLookAndFeel.get();
    }
  }

  private static void assertDiagnosticLayout(
      JDialog window, CampaignPropertiesDialog dialog, boolean atLowerStop) throws Exception {
    var panel = findComponent(dialog, TokenPropertiesManagementPanel.class);
    var split = findComponent(panel, JSplitPane.class);
    SwingUtilities.invokeAndWait(
        () -> {
          panel.getTokenTypeList().setSelectedValue("Basic", true);
          modeButton(panel, "textModeButton").doClick(0);
          window.setModal(false);
          window.setSize(900, 780);
          window.setVisible(true);
          // Recreate the split-pane dimensions from the owner-operated failure.
          window.setSize(
              window.getWidth() + 720 - split.getWidth(),
              window.getHeight() + 610 - split.getHeight());
        });
    SwingUtilities.invokeAndWait(
        () -> {
          int maximum = split.getMaximumDividerLocation();
          split.setDividerLocation(
              atLowerStop ? maximum : (split.getMinimumDividerLocation() + maximum) / 2);
        });
    var text = findComponent(panel, RTextArea.class);
    var editor = (JScrollPane) SwingUtilities.getAncestorOfClass(JScrollPane.class, text);
    var layout = (BorderLayout) editor.getParent().getLayout();
    var tools = layout.getLayoutComponent(BorderLayout.NORTH);
    var diagnostic = (JScrollPane) layout.getLayoutComponent(BorderLayout.SOUTH);

    var triggerValidation =
        new FutureTask<>(
            () -> {
              int location = split.getUI().getDividerLocation(split);
              if (atLowerStop) {
                assertEquals(split.getMaximumDividerLocation(), location);
              }
              assertTextLayout(text, editor, tools, diagnostic);
              text.append("Broken (Short:0\n");
              modeButton(panel, "tableModeButton").doClick(0);
              return location;
            });
    SwingUtilities.invokeAndWait(triggerValidation);
    int initialLocation = triggerValidation.get();
    // Let the validation event and its queued UI update schedule normal Swing layout.
    SwingUtilities.invokeAndWait(() -> {});
    SwingUtilities.invokeAndWait(
        () -> {
          assertTrue(modeButton(panel, "textModeButton").isSelected());
          assertTrue(diagnostic.isShowing());
          int actual = split.getUI().getDividerLocation(split);
          int maximum = split.getMaximumDividerLocation();
          assertTrue(actual <= maximum, "Actual divider " + actual + " exceeds " + maximum);
          assertTextLayout(text, editor, tools, diagnostic);
          var lower = (Container) split.getBottomComponent();
          var bounds =
              SwingUtilities.convertRectangle(
                  diagnostic.getParent(), diagnostic.getBounds(), lower);
          assertTrue(new Rectangle(lower.getSize()).contains(bounds));
          if (!atLowerStop) {
            assertEquals(initialLocation, actual);
            assertEquals(initialLocation, split.getDividerLocation());
          }
        });
  }

  private static void layoutTree(Container container) {
    container.doLayout();
    for (var child : container.getComponents()) {
      if (child instanceof Container nested && child.isVisible()) {
        layoutTree(nested);
      }
    }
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

  private static Campaign campaignWithEmptyType() {
    var campaign = sampleCampaign();
    campaign.getTokenTypeMap().put("Empty", new ArrayList<>());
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
