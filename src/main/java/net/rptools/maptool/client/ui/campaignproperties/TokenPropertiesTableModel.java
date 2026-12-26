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

import java.io.Serial;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.swing.table.AbstractTableModel;
import net.rptools.maptool.language.I18N;
import net.rptools.maptool.model.TokenProperty;
import net.rptools.maptool.model.TokenPropertyDefinitions;
import net.rptools.maptool.model.permissions.Permissions;

/** Table model for the token properties type table. */
public class TokenPropertiesTableModel extends AbstractTableModel {

  /**
   * Record to hold strings that can also be edited via the macro editor. The strings are "wrapped"
   * in this class so we can register a cell editor for them.
   */
  public record LargeEditableText(String text) {}

  @Serial private static final long serialVersionUID = 3256444702936019250L;
  static final int STAT_SHEET_GM = 6;
  static final int STAT_SHEET_OWNER = 7;

  /**
   * Copy of the token type map from the campaign properties. This is used to populate the table. We
   * create an empty map to being with so that we don't get a null pointer exception when the table
   * is first displayed.
   */
  private Map<String, List<TokenProperty>> tokenTypeMap = new HashMap<>();

  /** The token property type on display in the table. */
  private String tokenType = "";

  /**
   * Set the token type to display in the table.
   *
   * @param propertyType the token type to display.
   */
  public void setPropertyType(String propertyType) {
    tokenType = propertyType;
    fireTableDataChanged();
  }

  @Override
  public int getRowCount() {
    List<TokenProperty> properties = tokenTypeMap.get(tokenType);
    return properties == null ? 0 : properties.size();
  }

  @Override
  public int getColumnCount() {
    return 8;
  }

  @Override
  public Object getValueAt(int rowIndex, int columnIndex) {
    List<TokenProperty> properties = tokenTypeMap.get(tokenType);
    TokenProperty property = properties.get(rowIndex);
    return switch (columnIndex) {
      case 0 -> property.getName();
      case 1 -> property.getShortName();
      case 2 -> property.getDisplayName();
      case 3 -> property.getDefaultValue();
      case 4 -> property.getEditorViewPermission().equals(Permissions.OWNER);
      case 5 -> property.getEditorEditPermission().equals(Permissions.OWNER);
      case STAT_SHEET_GM, STAT_SHEET_OWNER ->
          statSheetCheckbox(property.getStatSheetViewPermission(), columnIndex);
      default -> null;
    };
  }

  public String getColumnTooltipText(int column) {
    return switch (column) {
      case 0 -> I18N.getText("campaignPropertiesTable.column.name.description");
      case 1 -> I18N.getText("campaignPropertiesTable.column.shortName.description");
      case 2 -> I18N.getText("campaignPropertiesTable.column.displayName.description");
      case 3 -> I18N.getText("campaignPropertiesTable.column.default.description");
      case 4 -> I18N.getText("campaignPropertiesTable.column.playerViewable.description");
      case 5 -> I18N.getText("campaignPropertiesTable.column.playerEditable.description");
      case STAT_SHEET_GM, STAT_SHEET_OWNER ->
          I18N.getText("campaignPropertiesTable.column.statSheet.checkboxes");
      default -> "";
    };
  }

  @Override
  public String getColumnName(int column) {
    return switch (column) {
      case 0 -> I18N.getText("campaignPropertiesTable.column.name");
      case 1 -> I18N.getText("campaignPropertiesTable.column.shortName");
      case 2 -> I18N.getText("campaignPropertiesTable.column.displayName");
      case 3 -> I18N.getText("campaignPropertiesTable.column.defaultValue");
      case 4 -> I18N.getText("campaignPropertiesTable.column.playerViewable");
      case 5 -> I18N.getText("campaignPropertiesTable.column.playerEditable");
      case STAT_SHEET_GM -> I18N.getText("campaignPropertiesTable.column.statSheetGm");
      case STAT_SHEET_OWNER -> I18N.getText("campaignPropertiesTable.column.statSheetOwner");
      default -> "";
    };
  }

  @Override
  public Class<?> getColumnClass(int columnIndex) {
    return switch (columnIndex) {
      case 0, 1, 2 -> String.class;
      case 3 -> LargeEditableText.class;
      case 4, 5, STAT_SHEET_GM, STAT_SHEET_OWNER -> Boolean.class;
      default -> null;
    };
  }

  @Override
  public boolean isCellEditable(int rowIndex, int columnIndex) {
    if (columnIndex == 5) {
      return (boolean) getValueAt(rowIndex, 4);
    }
    if (columnIndex == STAT_SHEET_GM || columnIndex == STAT_SHEET_OWNER) {
      return getValueAt(rowIndex, columnIndex) instanceof Boolean;
    }
    return true;
  }

  @Override
  public void setValueAt(Object aValue, int rowIndex, int columnIndex) {
    List<TokenProperty> properties = tokenTypeMap.get(tokenType);
    TokenProperty tokenProperty = properties.get(rowIndex);

    switch (columnIndex) {
      case 0 -> {
        String name = (String) aValue;
        if (getNameError(name, rowIndex) == null) {
          tokenProperty.setName(name);
        }
      }
      case 1 -> tokenProperty.setShortName((String) aValue);
      case 2 -> tokenProperty.setDisplayName((String) aValue);
      case 3 -> tokenProperty.setDefaultValue((String) aValue);
      case 4 -> {
        tokenProperty.setEditorViewPermission((boolean) aValue);
        if (!TokenPropertyDefinitions.hasSupportedEditorPermissions(
            tokenProperty.getEditorViewPermission(), tokenProperty.getEditorEditPermission())) {
          tokenProperty.setEditorEditPermission(Permissions.GM);
        }
        fireTableCellUpdated(rowIndex, 5);
      }
      case 5 -> {
        var edit = (boolean) aValue ? Permissions.OWNER : Permissions.GM;
        if (TokenPropertyDefinitions.hasSupportedEditorPermissions(
            tokenProperty.getEditorViewPermission(), edit)) {
          tokenProperty.setEditorEditPermission(edit);
        }
      }
      case STAT_SHEET_GM, STAT_SHEET_OWNER -> {
        if (isCellEditable(rowIndex, columnIndex)) {
          boolean gm =
              columnIndex == STAT_SHEET_GM
                  ? (boolean) aValue
                  : (boolean) getValueAt(rowIndex, STAT_SHEET_GM);
          boolean owner =
              columnIndex == STAT_SHEET_OWNER
                  ? (boolean) aValue
                  : (boolean) getValueAt(rowIndex, STAT_SHEET_OWNER);
          tokenProperty.setStatSheetViewPermission(
              gm
                  ? (owner ? Permissions.ALL : Permissions.GM)
                  : (owner ? Permissions.OWNER : Permissions.NONE));
          fireTableCellUpdated(rowIndex, columnIndex);
        }
      }
    }
  }

  private static Object statSheetCheckbox(Permissions permission, int column) {
    return switch (permission) {
      case NONE -> false;
      case ALL -> true;
      case GM -> column == STAT_SHEET_GM;
      case OWNER -> column == STAT_SHEET_OWNER;
      // Extended values can still be shown and edited in Text.
      default -> permission;
    };
  }

  String getNameError(String name, int row) {
    var properties = tokenTypeMap.get(tokenType);
    if (java.util.Objects.equals(name, properties.get(row).getName())) {
      return null;
    }
    if (TokenPropertyDefinitions.isMissingName(name)) {
      return I18N.getText("campaignPropertiesText.error.name");
    }
    if (TokenPropertyDefinitions.findName(properties, name, row) >= 0) {
      return I18N.getText("campaignPropertiesTable.error.duplicateName", name);
    }
    return null;
  }

  /** Adds a new token property, with a generated name. */
  public void addProperty(int selectedRow) {
    List<TokenProperty> properties = tokenTypeMap.get(tokenType);

    String newName;
    int seq = 1;
    do {
      newName = I18N.getText("campaignPropertiesDialog.newTokenPropertyDefaultName", seq++);
    } while (TokenPropertyDefinitions.findName(properties, newName, -1) >= 0);

    int row = selectedRow == -1 ? properties.size() : selectedRow;
    properties.add(row, new TokenProperty(newName));
    fireTableRowsInserted(row, row);
  }

  /**
   * Deletes the selected token property.
   *
   * @param selectedRow the selected row to delete.
   */
  public void deleteProperty(int selectedRow) {
    List<TokenProperty> properties = tokenTypeMap.get(tokenType);
    properties.remove(selectedRow);
    fireTableRowsDeleted(selectedRow, selectedRow);
  }

  public void movePropertyUp(int selectedRow) {
    List<TokenProperty> properties = tokenTypeMap.get(tokenType);
    if (selectedRow <= 0 || selectedRow >= properties.size()) {
      // Either already at the top or a nonsense index.
      throw new ArrayIndexOutOfBoundsException(selectedRow);
    }

    Collections.swap(properties, selectedRow - 1, selectedRow);
    fireTableRowsUpdated(selectedRow - 1, selectedRow);
  }

  public void movePropertyDown(int selectedRow) {
    List<TokenProperty> properties = tokenTypeMap.get(tokenType);
    if (selectedRow < 0 || selectedRow >= properties.size() - 1) {
      // Either already at the bottom or a nonsense index.
      throw new ArrayIndexOutOfBoundsException(selectedRow);
    }

    Collections.swap(properties, selectedRow, selectedRow + 1);
    fireTableRowsUpdated(selectedRow, selectedRow + 1);
  }

  /**
   * Sets the token type map used to populate the table.
   *
   * @param tokenTypeMap the token type map.
   */
  public void setPropertyTypeMap(Map<String, List<TokenProperty>> tokenTypeMap) {
    this.tokenTypeMap = tokenTypeMap;
  }
}
