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
package net.rptools.maptool.client.ui.exportdialog;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.io.File;
import org.junit.jupiter.api.Test;

class ExportDialogLocationTest {
  @Test
  void blankLocationIsRejected() {
    assertNull(ExportDialog.toLocalExportFile(null));
    assertNull(ExportDialog.toLocalExportFile(""));
    assertNull(ExportDialog.toLocalExportFile("   "));
  }

  @Test
  void pngExtensionIsAddedWhenMissing() {
    assertEquals(
        new File("shot").getAbsolutePath() + ".png",
        ExportDialog.toLocalExportFile(" shot ").getAbsolutePath());
  }

  @Test
  void existingPngExtensionIsKept() {
    assertEquals(new File("shot.PNG"), ExportDialog.toLocalExportFile("shot.PNG"));
  }
}
