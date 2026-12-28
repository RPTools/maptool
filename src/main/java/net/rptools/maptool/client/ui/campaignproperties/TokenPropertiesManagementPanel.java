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

import com.jidesoft.grid.TableUtils;
import java.awt.*;
import java.awt.event.MouseEvent;
import java.util.*;
import java.util.List;
import java.util.stream.Stream;
import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.event.HyperlinkEvent;
import javax.swing.table.JTableHeader;
import javax.swing.table.TableCellRenderer;
import javax.swing.table.TableColumn;
import javax.swing.text.BadLocationException;
import net.rptools.maptool.client.MapTool;
import net.rptools.maptool.client.swing.AbeillePanel;
import net.rptools.maptool.client.swing.TableCellEditorEnumCombo;
import net.rptools.maptool.client.swing.TextFieldEditorWithPopup;
import net.rptools.maptool.client.swing.table.MultiLineTableHeaderRenderer;
import net.rptools.maptool.client.ui.campaignproperties.TokenPropertiesTableModel.LargeEditableText;
import net.rptools.maptool.client.ui.sheet.stats.StatSheetComboBoxRenderer;
import net.rptools.maptool.client.ui.theme.Icons;
import net.rptools.maptool.client.ui.theme.RessourceManager;
import net.rptools.maptool.language.I18N;
import net.rptools.maptool.model.*;
import net.rptools.maptool.model.permissions.Permissions;
import net.rptools.maptool.model.sheet.stats.StatSheet;
import net.rptools.maptool.model.sheet.stats.StatSheetLocation;
import net.rptools.maptool.model.sheet.stats.StatSheetManager;
import net.rptools.maptool.model.sheet.stats.StatSheetProperties;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.fife.ui.rtextarea.RTextArea;

public class TokenPropertiesManagementPanel extends AbeillePanel<CampaignProperties> {
  private static final Logger log = LogManager.getLogger(TokenPropertiesManagementPanel.class);
  private static final int MINIMUM_EDITOR_ROWS = 3;
  private final Map<String, List<TokenProperty>> tokenTypeMap = new HashMap<>();
  private final Map<String, StatSheetProperties> tokenTypeStatSheetMap = new HashMap<>();
  private String editingType;
  private boolean changingType;
  private boolean textMode;
  private String loadedText = "";
  private final RTextArea propertyText = new RTextArea(8, 30);
  private final JTextArea textErrors = new JTextArea();
  private final JScrollPane textErrorScroll = new JScrollPane(textErrors);
  private final JLabel tableError = new JLabel();
  private final JButton revertTextButton = new JButton(I18N.getText("Button.revert"));

  private final Map<String, String> originalTypeDestinations = new HashMap<>();

  private String defaultPropertyType;

  public TokenPropertiesManagementPanel() {
    super(new TokenPropertiesManagementPanelView().getRootComponent());

    panelInit();
    configurePropertyViews();
  }

  public void copyCampaignToUI(CampaignProperties cp) {
    originalTypeDestinations.clear();
    cp.getTokenTypeMap().keySet().forEach(type -> originalTypeDestinations.put(type, type));
    reloadDefinitions(cp);
  }

  void reloadDefinitions(CampaignProperties cp) {
    var table = getTokenPropertiesTable();
    if (table.isEditing()) {
      table.getCellEditor().cancelCellEditing();
    }
    defaultPropertyType = cp.getDefaultTokenPropertyType();
    tokenTypeStatSheetMap.clear();
    tokenTypeMap.clear();
    cp.getTokenTypeMap()
        .forEach(
            (type, properties) -> {
              tokenTypeMap.put(type, copyDefinitions(properties));
              tokenTypeStatSheetMap.put(type, cp.getTokenTypeDefaultStatSheet(type));
            });
    updateTypeList(editingType);
  }

  public void copyUIToCampaign(Campaign campaign) {
    campaign.getTokenTypeMap().clear();
    tokenTypeMap.forEach(
        (type, properties) -> {
          campaign.getTokenTypeMap().put(type, copyDefinitions(properties));
          campaign.setTokenTypeDefaultSheetId(type, tokenTypeStatSheetMap.get(type));
        });
    campaign.setDefaultTokenPropertyType(defaultPropertyType);
  }

  private static List<TokenProperty> copyDefinitions(List<TokenProperty> properties) {
    return new ArrayList<>(properties.stream().map(TokenProperty::new).toList());
  }

  private boolean finishCellEditing() {
    var table = getTokenPropertiesTable();
    return !table.isEditing() || table.getCellEditor().stopCellEditing();
  }

  boolean finishEditing() {
    return textMode ? applyTextDraft() : finishCellEditing();
  }

  boolean hasPendingDefinitionEdits(Campaign campaign) {
    var current = campaign.getTokenTypeMap();
    return hasDirtyText()
        || getTokenPropertiesTable().isEditing()
        || originalTypeDestinations.entrySet().stream()
            .anyMatch(entry -> !entry.getKey().equals(entry.getValue()))
        || !Objects.equals(
            defaultPropertyType, campaign.getCampaignProperties().getDefaultTokenPropertyType())
        || !current.keySet().equals(tokenTypeMap.keySet())
        || tokenTypeStatSheetMap.entrySet().stream()
            .anyMatch(
                entry ->
                    !Objects.equals(
                        entry.getValue(), campaign.getTokenTypeDefaultSheetId(entry.getKey())))
        || tokenTypeMap.entrySet().stream()
            .anyMatch(
                entry ->
                    !TokenPropertyDefinitions.sameDefinitions(
                        entry.getValue(), current.get(entry.getKey())));
  }

  private boolean hasDirtyText() {
    return textMode && editingType != null && !loadedText.equals(propertyText.getText());
  }

  private void configurePropertyViews() {
    var cards = (JPanel) getComponent("propertyViews");
    var layout = new CardLayout();
    var scrollPane = getTableScrollPane();
    var tableCard =
        new JPanel(new BorderLayout()) {
          @Override
          public Dimension getMinimumSize() {
            var minimum = super.getMinimumSize();
            // CardLayout measures hidden cards too.
            if (isVisible() && getTokenPropertiesTable().getRowCount() > 0) {
              int height =
                  minimumTableScrollHeight(scrollPane, getWidth()) + verticalInsets(getInsets());
              if (tableError.isVisible()) {
                height += tableError.getPreferredSize().height;
              }
              minimum.height = Math.max(minimum.height, height);
            }
            return minimum;
          }
        };
    cards.remove(scrollPane);
    tableCard.add(scrollPane, BorderLayout.CENTER);
    // Keep feedback above the rows, even when the selected row is near the bottom.
    tableCard.add(tableError, BorderLayout.NORTH);
    tableError.setVisible(false);
    cards.setLayout(layout);
    cards.add(tableCard, "table");

    var editorScroll = new JScrollPane(propertyText);
    var textTools = new JPanel(new BorderLayout(4, 0));
    var textLayout = new BorderLayout(0, 4);
    var textCard =
        new JPanel(textLayout) {
          @Override
          public Dimension getMinimumSize() {
            var minimum = super.getMinimumSize();
            // CardLayout also measures hidden cards. Keep the Text floor out of Table mode.
            if (isVisible()) {
              int rowHeight = propertyText.getFontMetrics(propertyText.getFont()).getHeight();
              int height =
                  MINIMUM_EDITOR_ROWS * rowHeight
                      + verticalInsets(propertyText.getInsets())
                      + verticalInsets(editorScroll.getInsets())
                      + verticalInsets(getInsets())
                      + textTools.getPreferredSize().height
                      + textLayout.getVgap();
              var viewportBorder = editorScroll.getViewportBorder();
              if (viewportBorder != null) {
                height += verticalInsets(viewportBorder.getBorderInsets(editorScroll));
              }
              if (textErrorScroll.isVisible()) {
                height += textErrorScroll.getPreferredSize().height + textLayout.getVgap();
              }
              minimum.height = Math.max(minimum.height, height);
            }
            return minimum;
          }
        };
    var help = new JLabel(I18N.getText("campaignPropertiesText.help"));
    help.setLabelFor(propertyText);
    help.setToolTipText(I18N.getText("campaignPropertiesText.syntax"));
    propertyText.getAccessibleContext().setAccessibleDescription(help.getToolTipText());
    textTools.add(help, BorderLayout.CENTER);
    textTools.add(revertTextButton, BorderLayout.LINE_END);
    textCard.add(textTools, BorderLayout.NORTH);
    propertyText.setLineWrap(true);
    propertyText.setWrapStyleWord(true);
    var focusManager = KeyboardFocusManager.getCurrentKeyboardFocusManager();
    propertyText.setFocusTraversalKeys(
        KeyboardFocusManager.FORWARD_TRAVERSAL_KEYS,
        focusManager.getDefaultFocusTraversalKeys(KeyboardFocusManager.FORWARD_TRAVERSAL_KEYS));
    propertyText.setFocusTraversalKeys(
        KeyboardFocusManager.BACKWARD_TRAVERSAL_KEYS,
        focusManager.getDefaultFocusTraversalKeys(KeyboardFocusManager.BACKWARD_TRAVERSAL_KEYS));
    textCard.add(editorScroll, BorderLayout.CENTER);
    textErrors.setEditable(false);
    textErrors.setLineWrap(true);
    textErrors.setWrapStyleWord(true);
    textErrors.setRows(3);
    textErrorScroll.setVisible(false);
    textCard.add(textErrorScroll, BorderLayout.SOUTH);
    cards.add(textCard, "text");

    revertTextButton.addActionListener(
        e -> {
          loadTextDraft();
          propertyText.requestFocusInWindow();
        });
    revertTextButton.setEnabled(false);
    propertyText
        .getDocument()
        .addDocumentListener(
            new DocumentListener() {
              private void textChanged() {
                textErrorScroll.setVisible(false);
                revertTextButton.setEnabled(hasDirtyText());
              }

              @Override
              public void insertUpdate(DocumentEvent event) {
                textChanged();
              }

              @Override
              public void removeUpdate(DocumentEvent event) {
                textChanged();
              }

              @Override
              public void changedUpdate(DocumentEvent event) {
                textChanged();
              }
            });

    var tableButton = (JRadioButton) getComponent("tableModeButton");
    var textButton = (JRadioButton) getComponent("textModeButton");
    var group = new ButtonGroup();
    group.add(tableButton);
    group.add(textButton);
    tableButton.setSelected(true);
    textButton.setEnabled(false);
    tableButton.addActionListener(e -> switchMode(false, cards, layout));
    textButton.addActionListener(e -> switchMode(true, cards, layout));
  }

  private static int verticalInsets(Insets insets) {
    return insets.top + insets.bottom;
  }

  private int minimumTableScrollHeight(JScrollPane scroll, int width) {
    var table = getTokenPropertiesTable();
    int rowHeight = table.getRowHeight(0);
    int height = rowHeight;
    var header = table.getTableHeader();
    if (header != null && header.isVisible()) {
      height += header.getPreferredSize().height;
    }
    var insets = scroll.getInsets();
    height += verticalInsets(insets);
    int viewportWidth = width - insets.left - insets.right;
    var viewportBorder = scroll.getViewportBorder();
    if (viewportBorder != null) {
      var borderInsets = viewportBorder.getBorderInsets(scroll);
      height += verticalInsets(borderInsets);
      viewportWidth -= borderInsets.left + borderInsets.right;
    }
    // At the one-row floor, extra rows can require a vertical bar and reduce the available width.
    int verticalPolicy = scroll.getVerticalScrollBarPolicy();
    if (verticalPolicy == JScrollPane.VERTICAL_SCROLLBAR_ALWAYS
        || (verticalPolicy == JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED
            && table.getPreferredSize().height > rowHeight)) {
      viewportWidth -= scroll.getVerticalScrollBar().getPreferredSize().width;
    }
    int horizontalPolicy = scroll.getHorizontalScrollBarPolicy();
    if (horizontalPolicy == JScrollPane.HORIZONTAL_SCROLLBAR_ALWAYS
        || (horizontalPolicy == JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED
            && !table.getScrollableTracksViewportWidth()
            && table.getPreferredSize().width > viewportWidth)) {
      height += scroll.getHorizontalScrollBar().getPreferredSize().height;
    }
    return height;
  }

  private void applyPopulatedTableMinimum(boolean wasEmpty) {
    var table = getTokenPropertiesTable();
    if (!wasEmpty || textMode || table.getRowCount() == 0) {
      return;
    }
    applyActiveCardMinimum(table);
  }

  private void applyActiveCardMinimum(JComponent activeCardContent) {
    var splitPane =
        (JSplitPane) SwingUtilities.getAncestorOfClass(JSplitPane.class, activeCardContent);
    splitPane.revalidate();
    EventQueue.invokeLater(
        () -> {
          if (activeCardContent.isShowing()) {
            int maximum = splitPane.getMaximumDividerLocation();
            if (splitPane.getUI().getDividerLocation(splitPane) > maximum) {
              splitPane.setDividerLocation(maximum);
            }
          }
        });
  }

  private void switchMode(boolean showText, JPanel cards, CardLayout layout) {
    if (showText == textMode) {
      return;
    }
    if (!finishEditing()) {
      ((JRadioButton) getComponent(textMode ? "textModeButton" : "tableModeButton"))
          .setSelected(true);
      return;
    }
    textMode = showText;
    layout.show(cards, textMode ? "text" : "table");
    updatePropertyButtons();
    if (textMode) {
      loadTextDraft();
      propertyText.requestFocusInWindow();
    } else {
      getTokenPropertiesTable().requestFocusInWindow();
    }
    applyActiveCardMinimum(textMode ? propertyText : getTokenPropertiesTable());
  }

  private void loadTextDraft() {
    var definitions = tokenTypeMap.get(editingType);
    loadedText = definitions == null ? "" : TokenPropertyTextCodec.format(definitions);
    propertyText.setText(loadedText);
    propertyText.setEditable(definitions != null);
    propertyText.setCaretPosition(0);
    propertyText.discardAllEdits();
    textErrorScroll.setVisible(false);
    revertTextButton.setEnabled(false);
  }

  private boolean applyTextDraft() {
    if (!hasDirtyText()) {
      return true;
    }
    String text = propertyText.getText();
    var result = TokenPropertyTextCodec.parse(text, tokenTypeMap.get(editingType));
    if (!result.errors().isEmpty()) {
      showTextErrors(result.errors());
      return false;
    }
    if (result.properties().isEmpty()
        && !tokenTypeMap.get(editingType).isEmpty()
        && !MapTool.confirm("campaignPropertiesText.confirmClear", editingType)) {
      propertyText.requestFocusInWindow();
      return false;
    }
    tokenTypeMap.put(editingType, result.properties());
    getTokenPropertiesTableModel().setPropertyType(editingType);
    loadedText = text;
    revertTextButton.setEnabled(false);
    textErrorScroll.setVisible(false);
    return true;
  }

  private void showTextErrors(List<TokenPropertyTextCodec.Diagnostic> errors) {
    textErrors.setText(
        String.join(
            "\n",
            errors.stream()
                .map(
                    error ->
                        I18N.getText(
                            "campaignPropertiesText.error.line",
                            error.line(),
                            I18N.getText(error.messageKey(), error.arguments())))
                .toList()));
    textErrors.setCaretPosition(0);
    textErrorScroll.setVisible(true);
    var splitPane =
        (JSplitPane) SwingUtilities.getAncestorOfClass(JSplitPane.class, textErrorScroll);
    splitPane.revalidate();
    splitPane.repaint();
    int line = errors.getFirst().line() - 1;
    try {
      int end = propertyText.getLineEndOffset(line);
      if (line < propertyText.getLineCount() - 1) {
        end--;
      }
      propertyText.select(propertyText.getLineStartOffset(line), end);
    } catch (BadLocationException e) {
      log.debug("Cannot select property text line {}", line + 1, e);
    }
    EventQueue.invokeLater(
        () -> {
          // Allow validation to propagate the diagnostic's minimum before checking the divider.
          if (textErrorScroll.isVisible()) {
            int maximum = splitPane.getMaximumDividerLocation();
            if (splitPane.getUI().getDividerLocation(splitPane) > maximum) {
              splitPane.setDividerLocation(maximum);
            }
          }
          propertyText.requestFocusInWindow();
        });
  }

  public JList getTokenTypeList() {
    JList list = (JList) getComponent("tokenTypeList");
    if (list == null) {
      list = new JList();
    }
    return list;
  }

  public JTextField getTokenTypeName() {
    return (JTextField) getComponent("tokenTypeName");
  }

  public JButton getTypeAddButton() {
    return (JButton) getComponent("typeAddButton");
  }

  public JButton getTypeDeleteButton() {
    return (JButton) getComponent("typeDeleteButton");
  }

  public JButton getTypeDuplicateButton() {
    return (JButton) getComponent("typeDuplicateButton");
  }

  public JButton getPropertyMoveUpButton() {
    return (JButton) getComponent("propertyMoveUpButton");
  }

  public JButton getPropertyMoveDownButton() {
    return (JButton) getComponent("propertyMoveDownButton");
  }

  public JButton getPropertyAddButton() {
    return (JButton) getComponent("propertyAddButton");
  }

  public JButton getPropertyDeleteButton() {
    return (JButton) getComponent("propertyDeleteButton");
  }

  public JTable getTokenPropertiesTable() {
    return (JTable) getComponent("propertiesTable");
  }

  public JComboBox getStatSheetLocationComboBox() {
    return (JComboBox) getComponent("statSheetLocationComboBox");
  }

  public JComboBox<StatSheet> getStatSheetComboBox() {
    return (JComboBox) getComponent("statSheetComboBox");
  }

  public JButton getTypeSetAsDefault() {
    return (JButton) getComponent("typeDefaultButton");
  }

  public JButton getHelpButton() {
    return (JButton) getComponent("helpButton");
  }

  public JPanel getDescriptionContainer() {
    return (JPanel) getComponent("descriptionContainer");
  }

  public TokenPropertiesTableModel getTokenPropertiesTableModel() {
    return (TokenPropertiesTableModel) getTokenPropertiesTable().getModel();
  }

  public JScrollPane getTableScrollPane() {
    return (JScrollPane) getComponent("tokenPropertiesTableScrollPane");
  }

  public void initTypeAddButton() {
    var button = getTypeAddButton();
    button.setIcon(RessourceManager.getSmallIcon(Icons.ACTION_NEW));
    button.addActionListener(
        e ->
            EventQueue.invokeLater(
                () -> {
                  if (!finishEditing()) {
                    return;
                  }
                  // First find a unique name, there are so few entries we don't have to worry
                  // about being fancy
                  int seq = 1;
                  String name =
                      I18N.getText("campaignPropertiesDialog.newTokenTypeDefaultName", seq);
                  while (hasTypeNameConflict(name, null)) {
                    seq++;
                    name = I18N.getText("campaignPropertiesDialog.newTokenTypeDefaultName", seq);
                  }

                  var newName =
                      (String)
                          JOptionPane.showInputDialog(
                              this,
                              I18N.getText("campaignPropertiesDialog.newTokenTypeName"),
                              I18N.getText("campaignPropertiesDialog.newTokenTypeTitle"),
                              JOptionPane.PLAIN_MESSAGE,
                              null,
                              null,
                              name);
                  if (newName != null && checkTypeName(newName, null)) {
                    tokenTypeMap.put(newName, new LinkedList<>());
                    updateTypeList(newName);
                  }
                }));
  }

  public void initTypeDeleteButton() {
    var button = getTypeDeleteButton();
    button.setIcon(RessourceManager.getSmallIcon(Icons.ACTION_DELETE));
    button.addActionListener(
        e -> {
          if (!finishEditing()) {
            return;
          }
          var type = (String) getTokenTypeList().getSelectedValue();
          if (type != null) {
            JPanel renameToPanel = new JPanel();
            JComboBox<String> types =
                new JComboBox<>(
                    tokenTypeMap.keySet().stream()
                        .filter(t -> !t.equals(type))
                        .map(String::toString)
                        .toArray(String[]::new));
            renameToPanel.add(
                new JLabel(I18N.getText("campaignPropertiesDialog.tokenTypeNameDeleteMessage")));
            renameToPanel.add(types);
            int option =
                JOptionPane.showConfirmDialog(
                    this,
                    renameToPanel,
                    I18N.getText("campaignPropertiesDialog.tokenTypeNameDeleteTitle", type),
                    JOptionPane.OK_CANCEL_OPTION);
            if (option == JOptionPane.OK_OPTION) {
              var newType = (String) types.getSelectedItem();
              if (newType != null) {
                reassignDraftType(type, newType);
                tokenTypeMap.remove(type);
                tokenTypeStatSheetMap.remove(type);
                updateTypeList(newType);
              }
            }
          }
        });
    button.setEnabled(false);
  }

  public void initTypeDefaultButton() {
    var button = getTypeSetAsDefault();
    button.setIcon(RessourceManager.getSmallIcon(Icons.ACTION_ACCEPT));
    button.addActionListener(
        l -> {
          var propertyType = (String) getTokenTypeList().getSelectedValue();
          if (propertyType != null) {
            defaultPropertyType = propertyType;
            button.setEnabled(false);
            var delButton = getTypeDeleteButton();
            delButton.setEnabled(false);
          }
        });

    button.setEnabled(false);
  }

  public void initPropertyMoveUpButton() {
    var button = getPropertyMoveUpButton();
    button.addActionListener(
        l -> {
          if (!finishCellEditing()) {
            return;
          }
          JTable propertiesTable = getTokenPropertiesTable();
          var selectedRow = propertiesTable.getSelectedRow();
          if (selectedRow <= 0) {
            return;
          }

          var model = getTokenPropertiesTableModel();
          model.movePropertyUp(selectedRow);
          --selectedRow;
          propertiesTable.setRowSelectionInterval(selectedRow, selectedRow);
          propertiesTable.scrollRectToVisible(propertiesTable.getCellRect(selectedRow, 0, true));
        });
    button.setEnabled(false);
  }

  public void initPropertyMoveDownButton() {
    var button = getPropertyMoveDownButton();
    button.addActionListener(
        l -> {
          if (!finishCellEditing()) {
            return;
          }
          JTable propertiesTable = getTokenPropertiesTable();
          var selectedRow = propertiesTable.getSelectedRow();
          if (selectedRow < 0 || selectedRow >= propertiesTable.getRowCount() - 1) {
            return;
          }

          var model = getTokenPropertiesTableModel();
          model.movePropertyDown(selectedRow);
          ++selectedRow;
          propertiesTable.setRowSelectionInterval(selectedRow, selectedRow);
          propertiesTable.scrollRectToVisible(propertiesTable.getCellRect(selectedRow, 0, true));
        });
    button.setEnabled(false);
  }

  public void initPropertyAddButton() {
    var button = getPropertyAddButton();
    button.addActionListener(
        e ->
            EventQueue.invokeLater(
                () -> {
                  if (!finishCellEditing()) {
                    return;
                  }
                  JTable propertiesTable = getTokenPropertiesTable();
                  var model = getTokenPropertiesTableModel();
                  // selected row is -1 for no selection causing property to be appended to list
                  // instead of inserted
                  int selectedRow = propertiesTable.getSelectedRow();
                  boolean wasEmpty = model.getRowCount() == 0;
                  model.addProperty(selectedRow);
                  applyPopulatedTableMinimum(wasEmpty);
                  int count = model.getRowCount();
                  propertiesTable.scrollRectToVisible(
                      propertiesTable.getCellRect(
                          selectedRow == -1 ? count - 1 : selectedRow, 0, true));
                  propertiesTable.repaint();
                }));
    button.setEnabled(false);
  }

  public void initPropertyDeleteButton() {
    var button = getPropertyDeleteButton();
    button.addActionListener(
        e ->
            EventQueue.invokeLater(
                () -> {
                  if (!finishCellEditing()) {
                    return;
                  }
                  var model = getTokenPropertiesTableModel();
                  int row = getTokenPropertiesTable().getSelectedRow();
                  if (row >= 0) {
                    model.deleteProperty(row);
                  }
                }));
    button.setEnabled(false);
  }

  public void initTypeDuplicateButton() {
    var button = getTypeDuplicateButton();
    button.setIcon(RessourceManager.getSmallIcon(Icons.ACTION_COPY));
    button.addActionListener(
        e ->
            EventQueue.invokeLater(
                () -> {
                  if (!finishEditing()) {
                    return;
                  }
                  log.info("Type Duplicate - button action");
                  var propertyType = (String) getTokenTypeList().getSelectedValue();
                  if (propertyType != null) {
                    String baseName = propertyType + "@";
                    String newName = baseName;
                    int suffix = 2;
                    while (hasTypeNameConflict(newName, null)) {
                      newName = baseName + suffix++;
                    }
                    tokenTypeMap.put(newName, copyDefinitions(tokenTypeMap.get(propertyType)));
                    updateTypeList(newName);
                  }
                }));
    button.setEnabled(false);
  }

  public void initDescriptionContainer() {
    getDescriptionContainer().setVisible(false);
    var scroll = (JScrollPane) getComponent("textFormatHelpScrollPane");
    var help = new JEditorPane("text/html", "");
    help.setEditable(false);
    help.setFont(UIManager.getFont("Label.font"));
    help.putClientProperty(JEditorPane.HONOR_DISPLAY_PROPERTIES, Boolean.TRUE);
    String heading = I18N.getText("campaignPropertiesText.help.heading");
    help.getAccessibleContext().setAccessibleName(heading);
    help.addHyperlinkListener(
        event -> {
          if (event.getEventType() == HyperlinkEvent.EventType.ACTIVATED) {
            MapTool.showDocument(event.getURL().toString());
          }
        });
    help.setText(
        """
        <html><body>
        <p><b>%s</b> %s</p>
        <p><b>%s</b> %s</p>
        <p><code>@Defense (Def):10</code></p>
        <p><b>JSON</b> %s</p>
        <p><code>!{"name":"Journal", "defaultValue":"First line\\nSecond line", "statSheetViewPermission":"ALLIED", "editorViewPermission":"OWNER", "editorEditPermission":"GM"}</code></p>
        <p>%s</p>
        <p>%s
        <a href="https://wiki.rptools.info/index.php/Introduction_to_Properties">%s</a>
        &middot; <a href="https://wiki.rptools.info/index.php/Token_Property">%s</a></p>
        </body></html>
        """
            .formatted(
                heading,
                I18N.getText("campaignPropertiesText.help.lines"),
                I18N.getText("campaignPropertiesText.help.simpleHeading"),
                I18N.getText(
                    "campaignPropertiesText.help.simple",
                    "<code>*</code>",
                    "<code>@</code>",
                    "<code>#</code>"),
                I18N.getText(
                    "campaignPropertiesText.help.json", "<code>!{</code>", "<code>\\n</code>"),
                I18N.getText("campaignPropertiesText.help.tip"),
                I18N.getText("campaignPropertiesText.help.background"),
                I18N.getText("campaignPropertiesText.help.introductionLink"),
                I18N.getText("campaignPropertiesText.help.tokenPropertyLink")));
    help.setCaretPosition(0);
    scroll.setViewportView(help);
    int lineHeight = help.getFontMetrics(help.getFont()).getHeight();
    scroll.setMinimumSize(new Dimension(0, lineHeight * 3));
    scroll.setPreferredSize(new Dimension(0, lineHeight * 8));
  }

  public void initHelpButton() {
    var button = getHelpButton();
    button.addActionListener(
        e ->
            EventQueue.invokeLater(
                () -> {
                  JPanel helpText = getDescriptionContainer();
                  helpText.setVisible(!helpText.isVisible());
                  button.setSelected(helpText.isVisible());
                }));
    button.setEnabled(true);
  }

  @SuppressWarnings("unused")
  public void initPropertyTable() {
    var propertyTable = getTokenPropertiesTable();
    propertyTable.setRowHeight(propertyTable.getRowHeight() + 8);
    propertyTable.setModel(new TokenPropertiesTableModel());

    propertyTable.setDefaultEditor(
        LargeEditableText.class, new TextFieldEditorWithPopup().getAsCellEditor());
    propertyTable.setDefaultEditor(
        Permissions.class, new TableCellEditorEnumCombo(Permissions.class, true));
    var nameField = new JTextField();
    propertyTable
        .getColumnModel()
        .getColumn(0)
        .setCellEditor(
            new DefaultCellEditor(nameField) {
              @Override
              public boolean stopCellEditing() {
                int row = propertyTable.convertRowIndexToModel(propertyTable.getEditingRow());
                String error =
                    getTokenPropertiesTableModel().getNameError(nameField.getText(), row);
                String feedback =
                    error == null
                        ? null
                        : I18N.getText("campaignPropertiesTable.error.recover", error);
                tableError.setText(feedback);
                tableError.setVisible(error != null);
                nameField.getAccessibleContext().setAccessibleDescription(feedback);
                if (error != null) {
                  EventQueue.invokeLater(nameField::requestFocusInWindow);
                  return false;
                }
                return super.stopCellEditing();
              }

              @Override
              public void cancelCellEditing() {
                tableError.setVisible(false);
                nameField.getAccessibleContext().setAccessibleDescription(null);
                super.cancelCellEditing();
              }
            });
    propertyTable
        .getSelectionModel()
        .addListSelectionListener(
            e -> {
              if (!e.getValueIsAdjusting()) {
                updatePropertyButtons();
              }
            });
  }

  private void updatePropertyButtons() {
    var table = getTokenPropertiesTable();
    int row = table.getSelectedRow();
    boolean showTable = !textMode && editingType != null;
    getPropertyAddButton().setEnabled(showTable);
    getPropertyDeleteButton().setEnabled(showTable && row >= 0);
    getPropertyMoveUpButton().setEnabled(showTable && row > 0);
    getPropertyMoveDownButton().setEnabled(showTable && row >= 0 && row < table.getRowCount() - 1);
  }

  public void initTokenTypeName() {
    var field = getTokenTypeName();
    field.setEditable(false);
    field.addActionListener(
        event -> {
          if (!finishEditing()) {
            return;
          }
          var oldName = editingType;
          var newName = field.getText();
          if (!checkTypeName(newName, oldName)) {
            field.selectAll();
            return;
          }
          int option =
              JOptionPane.showConfirmDialog(
                  this,
                  I18N.getText("campaignPropertiesDialog.tokenTypeNameChangeWarning"),
                  I18N.getText("campaignPropertiesDialog.tokenTypeNameChangeTitle"),
                  JOptionPane.OK_CANCEL_OPTION,
                  JOptionPane.WARNING_MESSAGE);
          if (option == JOptionPane.OK_OPTION) {
            tokenTypeMap.put(newName, tokenTypeMap.remove(oldName));
            tokenTypeStatSheetMap.put(newName, tokenTypeStatSheetMap.remove(oldName));
            reassignDraftType(oldName, newName);
            updateTypeList(newName);
          }
        });
  }

  private boolean checkTypeName(String name, String currentName) {
    if (hasTypeNameConflict(name, currentName)) {
      JOptionPane.showMessageDialog(
          this,
          I18N.getText("campaignPropertiesDialog.tokenTypeNameExists", name),
          I18N.getText("msg.title.messageDialogError"),
          JOptionPane.ERROR_MESSAGE);
      return false;
    }
    return true;
  }

  private boolean hasTypeNameConflict(String name, String currentName) {
    return tokenTypeMap.keySet().stream()
        .anyMatch(type -> !type.equals(currentName) && name.equalsIgnoreCase(type));
  }

  private void reassignDraftType(String oldName, String newName) {
    if (oldName == null || newName == null || oldName.equals(newName)) {
      return;
    }
    if (defaultPropertyType.equals(oldName)) {
      defaultPropertyType = newName;
    }
    originalTypeDestinations.replaceAll(
        (original, destination) -> oldName.equals(destination) ? newName : destination);
  }

  public void initTypeList() {
    getTokenTypeList()
        .addListSelectionListener(
            e -> {
              if (changingType || e.getValueIsAdjusting()) {
                return;
              }
              var propertyType = (String) getTokenTypeList().getSelectedValue();
              if (Objects.equals(propertyType, editingType)) {
                return;
              }
              changingType = true;
              try {
                if (finishEditing()) {
                  bind(propertyType);
                } else {
                  getTokenTypeList().setSelectedValue(editingType, true);
                }
              } finally {
                changingType = false;
              }
            });
    getTokenTypeList().setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
    getTokenTypeList().setCellRenderer(new TokenTypeCellRenderer());
  }

  private void populateStatSheetComboBoxes(String propertyType) {
    var combo = getStatSheetComboBox();
    combo.removeAllItems();
    var ssManager = new StatSheetManager();
    ssManager.getOrderedStatSheets(propertyType).forEach(ss -> combo.addItem(ss));
    var statSheetProperty = tokenTypeStatSheetMap.get(propertyType);
    String id;
    if (statSheetProperty == null) {
      id = StatSheetManager.LEGACY_STATSHEET.id();
      tokenTypeStatSheetMap.put(propertyType, new StatSheetProperties(id, null));
    } else {
      id = statSheetProperty.id();
    }
    combo.setSelectedItem(ssManager.getStatSheet(id));
  }

  public void initStatSheetDetails() {
    var locationCombo = getStatSheetLocationComboBox();
    locationCombo.setEnabled(false);
    Arrays.stream(StatSheetLocation.values()).forEach(locationCombo::addItem);
    locationCombo.addActionListener(
        l -> {
          if (!changingType && getStatSheetLocationComboBox().hasFocus()) {
            var location = (StatSheetLocation) locationCombo.getSelectedItem();
            var tokenType = (String) getTokenTypeList().getSelectedValue();
            if (location != null && tokenType != null) {
              var id = tokenTypeStatSheetMap.get(tokenType).id();
              tokenTypeStatSheetMap.put(tokenType, new StatSheetProperties(id, location));
            }
          }
        });

    var combo = getStatSheetComboBox();
    combo.setEnabled(false);
    combo.setRenderer(new StatSheetComboBoxRenderer());
    final var ssManager = new StatSheetManager();
    combo.addActionListener(
        l -> {
          var ss = (StatSheet) combo.getSelectedItem();
          if (!changingType && getStatSheetComboBox().hasFocus()) {
            var tokenType = (String) getTokenTypeList().getSelectedValue();
            if (ss != null && tokenType != null) {
              var id = ss.id();
              var location = tokenTypeStatSheetMap.get(tokenType).location();
              tokenTypeStatSheetMap.put(tokenType, new StatSheetProperties(id, location));
              getStatSheetLocationComboBox().setSelectedItem(location);
            }
          }
          if (ssManager.isLocationUserSettable(ss)) {
            getStatSheetLocationComboBox().setEnabled(true);
          } else {
            getStatSheetLocationComboBox().setEnabled(false);
            getStatSheetLocationComboBox().setSelectedItem(null);
          }
        });
  }

  private void bind(String type) {
    editingType = type;
    boolean hasType = type != null;
    boolean nonDefaultType = hasType && !type.equals(defaultPropertyType);
    getTokenTypeName().setText(hasType ? type : "");
    getTokenTypeName().setEditable(hasType);
    var model = getTokenPropertiesTableModel();
    boolean wasEmpty = model.getRowCount() == 0;
    model.setPropertyType(type);
    applyPopulatedTableMinimum(wasEmpty);
    getTypeDeleteButton().setEnabled(nonDefaultType);
    getTypeDuplicateButton().setEnabled(hasType);
    getTypeSetAsDefault().setEnabled(nonDefaultType);
    getStatSheetComboBox().setEnabled(hasType);
    ((JRadioButton) getComponent("textModeButton")).setEnabled(hasType);
    if (hasType) {
      populateStatSheetComboBoxes(type);
    }
    updatePropertyButtons();
    if (textMode) {
      loadTextDraft();
    }
  }

  private void updateTypeList(String selectedType) {
    var types = getTokenTypeList();
    changingType = true;
    try {
      getTokenPropertiesTableModel().setPropertyTypeMap(tokenTypeMap);
      types.setModel(new TypeListModel());
      if (tokenTypeMap.containsKey(selectedType)) {
        types.setSelectedValue(selectedType, true);
      } else if (!tokenTypeMap.isEmpty()) {
        types.setSelectedIndex(0);
      }
      bind((String) types.getSelectedValue());
    } finally {
      changingType = false;
    }
  }

  public void prettify() {
    /* fix text areas to look like labels
     * dig down to the appropriate container level
     * then set the backgrounds to transparent
     */
    JPanel jPanel = getDescriptionContainer();
    Arrays.stream(jPanel.getComponents())
        .flatMap(
            c -> c instanceof JPanel panel ? Arrays.stream(panel.getComponents()) : Stream.empty())
        .forEach(
            c -> {
              if (c instanceof JTextField) {
                c.setBackground(c.getParent().getBackground());
              }
            });

    JTable propertyTable = getTokenPropertiesTable();
    TokenPropertiesTableModel model = (TokenPropertiesTableModel) propertyTable.getModel();

    propertyTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
    propertyTable.getTableHeader().setResizingAllowed(true);

    // Custom header that uses the column model to decide tooltips.
    JTableHeader header =
        new JTableHeader(propertyTable.getColumnModel()) {
          @Override
          public String getToolTipText(MouseEvent event) {
            int columnIndex = columnAtPoint(event.getPoint());
            return model.getColumnTooltipText(columnIndex);
          }
        };

    propertyTable.setTableHeader(header);

    // The custom renderer delegates to the default one.
    TableCellRenderer customHeaderRenderer = new MultiLineTableHeaderRenderer();

    for (int i = 0; i < propertyTable.getColumnCount(); i++) {
      TableColumn column = propertyTable.getColumnModel().getColumn(i);
      column.setHeaderRenderer(customHeaderRenderer);
    }
    TableUtils.autoResizeColumn(propertyTable, 3);
    propertyTable.doLayout();
  }

  private class TypeListModel extends AbstractListModel<String> {
    public String getElementAt(int index) {
      List<String> names = new ArrayList<String>(tokenTypeMap.keySet());
      Collections.sort(names);
      return names.get(index);
    }

    public int getSize() {
      return tokenTypeMap.size();
    }
  }

  /** Returns only original property types whose tokens need reassignment. */
  Map<String, String> getTypeReassignments() {
    var reassignments = new HashMap<>(originalTypeDestinations);
    reassignments.entrySet().removeIf(entry -> entry.getKey().equals(entry.getValue()));
    return reassignments;
  }

  /** A List cell renderer that calls out default property type. */
  private class TokenTypeCellRenderer extends JLabel implements ListCellRenderer {

    public TokenTypeCellRenderer() {
      setOpaque(true);
    }

    @Override
    public Component getListCellRendererComponent(
        JList list, Object value, int index, boolean isSelected, boolean cellHasFocus) {

      var val = value.toString();
      if (val.equals(defaultPropertyType)) {
        setText(
            "<html>"
                + val
                + "&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;<i>("
                + I18N.getString("TokenPropertiesPanel.defaultPropertyType")
                + ")</i></html>");
      } else {
        setText("<html>" + val + "</html>");
      }

      if (isSelected) {
        setBackground(list.getSelectionBackground());
        setForeground(list.getSelectionForeground());
      } else {
        setBackground(list.getBackground());
        setForeground(list.getForeground());
      }

      return this;
    }
  }
}
