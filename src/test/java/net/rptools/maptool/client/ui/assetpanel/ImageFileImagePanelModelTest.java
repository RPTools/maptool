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
package net.rptools.maptool.client.ui.assetpanel;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.nio.file.Path;
import net.rptools.lib.io.PackedFile;
import net.rptools.maptool.client.AppConstants;
import net.rptools.maptool.util.PersistenceUtil;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

public class ImageFileImagePanelModelTest {
  @TempDir Path tempDir;

  @Test
  void tokenDecorationsAreReadOncePerScan() throws Exception {
    try (var packedFile = new PackedFile(tempDir.resolve("Hero.rptok").toFile())) {
      packedFile.setProperty(PersistenceUtil.HERO_LAB, false);
      packedFile.save();
    }
    var directory = new AssetDirectory(tempDir.toFile(), AppConstants.IMAGE_FILE_FILTER);
    var model = new ImageFileImagePanelModel(directory, null);
    model.rescan(directory);

    var decorations = model.getDecorations(0);
    assertNotNull(decorations);
    assertSame(decorations, model.getDecorations(0));

    model.rescan(directory);
    assertNotSame(decorations, model.getDecorations(0));
  }
}
