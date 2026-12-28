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

import java.awt.EventQueue;
import javax.swing.*;

public class TokenPropertiesManagementPanelView {

  private JPanel mainPanel;
  private JPanel propertyEditorPane;

  private void createUIComponents() {
    propertyEditorPane = new PropertyEditorPane();
  }

  static final class PropertyEditorPane extends JPanel {
    private boolean dividerCheckPending;
    private int dividerCheckGeneration;

    @Override
    public void doLayout() {
      super.doLayout();
      if (!dividerCheckPending) {
        requestDividerCheck();
      }
    }

    void requestDividerCheck() {
      if (!isShowing()) {
        return;
      }
      // Let Swing finish validation and child layout before reading the current constraints.
      // An explicit request after revalidation supersedes a check queued before that validation.
      int generation = ++dividerCheckGeneration;
      dividerCheckPending = true;
      EventQueue.invokeLater(
          () -> {
            if (generation != dividerCheckGeneration) {
              return;
            }
            dividerCheckPending = false;
            reconcileDivider();
          });
    }

    private void reconcileDivider() {
      if (!isShowing()
          || !(getParent() instanceof JSplitPane split)
          || split.getTopComponent() == null) {
        return;
      }
      var insets = split.getInsets();
      int available = split.getHeight() - insets.top - insets.bottom - split.getDividerSize();
      int minimum = split.getTopComponent().getMinimumSize().height + getMinimumSize().height;
      if (available < minimum) {
        return;
      }
      int maximum = split.getMaximumDividerLocation();
      if (split.getUI().getDividerLocation(split) > maximum) {
        split.setDividerLocation(maximum);
      }
    }
  }

  public JComponent getRootComponent() {
    return mainPanel;
  }
}
