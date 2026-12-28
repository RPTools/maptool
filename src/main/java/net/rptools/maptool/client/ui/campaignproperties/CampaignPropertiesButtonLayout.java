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

import java.awt.*;

/** Wraps the campaign actions while keeping OK and Cancel at the trailing edge. */
final class CampaignPropertiesButtonLayout extends FlowLayout {
  private static final int GAP = 6;
  private final Component[] controls;

  CampaignPropertiesButtonLayout(Component... controls) {
    this.controls = controls.clone();
  }

  @Override
  public Dimension preferredLayoutSize(Container footer) {
    // BorderLayout asks for the footer height after assigning its width.
    int width = footer.getWidth();
    return arrange(footer, width > 0 ? width : Integer.MAX_VALUE, false);
  }

  @Override
  public void layoutContainer(Container footer) {
    arrange(footer, footer.getWidth(), true);
  }

  private Dimension arrange(Container footer, int width, boolean place) {
    Insets insets = footer.getInsets();
    int left = insets.left + GAP;
    int available = Math.max(1, width - left - insets.right - GAP);
    int y = insets.top + GAP;
    int preferredWidth = 0;
    int first = 0;
    int confirm = controls.length - 2;
    while (first < controls.length) {
      int end = first;
      int rowWidth = 0;
      int rowHeight = 0;
      while (end < controls.length) {
        Dimension size = controls[end].getPreferredSize();
        int nextWidth = rowWidth + (end == first ? 0 : GAP) + size.width;
        int needed =
            end == confirm
                ? nextWidth + GAP + controls[end + 1].getPreferredSize().width
                : nextWidth;
        if (end > first && needed > available) {
          break;
        }
        rowWidth = nextWidth;
        rowHeight = Math.max(rowHeight, size.height);
        end++;
      }

      if (place) {
        int x = left;
        int trailing = Math.max(0, available - rowWidth);
        for (int i = first; i < end; i++) {
          Dimension size = controls[i].getPreferredSize();
          if (i == Math.max(first, confirm)) {
            x += trailing;
          }
          controls[i].setBounds(
              x, y + (rowHeight - size.height) / 2, Math.min(size.width, available), size.height);
          x += size.width + GAP;
        }
      }
      preferredWidth = Math.max(preferredWidth, rowWidth);
      y += rowHeight + GAP;
      first = end;
    }
    return new Dimension(left + preferredWidth + GAP + insets.right, y + insets.bottom);
  }
}
