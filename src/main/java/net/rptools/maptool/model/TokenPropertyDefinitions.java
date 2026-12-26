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
package net.rptools.maptool.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.TreeMap;
import net.rptools.maptool.model.permissions.Permissions;

/** Name validation for ordered token property definitions within a single property type. */
public final class TokenPropertyDefinitions {
  private TokenPropertyDefinitions() {}

  /** A negative first row indicates a missing name. Row indexes are zero-based. */
  public record NameProblem(int row, int firstRow) {}

  public static List<NameProblem> validateNames(List<TokenProperty> properties) {
    var firstRows = new TreeMap<String, Integer>(String.CASE_INSENSITIVE_ORDER);
    var problems = new ArrayList<NameProblem>();
    for (int row = 0; row < properties.size(); row++) {
      String name = properties.get(row).getName();
      if (isMissingName(name)) {
        problems.add(new NameProblem(row, -1));
        continue;
      }
      Integer firstRow = firstRows.putIfAbsent(name, row);
      if (firstRow != null) {
        problems.add(new NameProblem(row, firstRow));
      }
    }
    return problems;
  }

  public static boolean isMissingName(String name) {
    return name == null || name.isBlank();
  }

  /** Returns whether the permissions can be authored using the campaign table's checkboxes. */
  public static boolean hasSupportedEditorPermissions(Permissions view, Permissions edit) {
    return (view == Permissions.OWNER && edit == Permissions.OWNER)
        || ((view == Permissions.OWNER || view == Permissions.GM) && edit == Permissions.GM);
  }

  /** Finds a case-insensitive match while excluding the row being renamed. */
  public static int findName(List<TokenProperty> properties, String name, int excludedRow) {
    for (int row = 0; row < properties.size(); row++) {
      if (row != excludedRow && name.equalsIgnoreCase(properties.get(row).getName())) {
        return row;
      }
    }
    return -1;
  }

  public static boolean sameDefinitions(List<TokenProperty> first, List<TokenProperty> second) {
    if (first.size() != second.size()) {
      return false;
    }
    var firstIterator = first.iterator();
    var secondIterator = second.iterator();
    while (firstIterator.hasNext()) {
      TokenProperty left = firstIterator.next();
      TokenProperty right = secondIterator.next();
      if (!Objects.equals(left.getName(), right.getName())
          || !Objects.equals(left.getShortName(), right.getShortName())
          || !Objects.equals(left.getDisplayName(), right.getDisplayName())
          || !Objects.equals(left.getDefaultValue(), right.getDefaultValue())
          || left.getStatSheetViewPermission() != right.getStatSheetViewPermission()
          || left.getEditorViewPermission() != right.getEditorViewPermission()
          || left.getEditorEditPermission() != right.getEditorEditPermission()) {
        return false;
      }
    }
    return true;
  }
}
