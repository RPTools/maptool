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
package net.rptools.maptool.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import net.rptools.lib.FileUtil;
import net.rptools.maptool.client.ui.MapToolFrame;
import net.rptools.maptool.client.ui.lookuptable.LookupTablePanel;
import net.rptools.maptool.model.AssetManager;
import net.rptools.maptool.model.Campaign;
import net.rptools.maptool.server.ServerCommand;
import org.apache.commons.io.FileUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

public class AddDefaultTablesTest {
  private static final File DEFAULT_LIBRARY = new File(AppConstants.UNZIP_DIR, "Default");

  @TempDir Path cacheDir;

  private File originalCacheDir;
  private boolean libraryExisted;

  @BeforeEach
  void setUp() throws Exception {
    originalCacheDir = swapCacheDir(cacheDir.toFile());
    libraryExisted = DEFAULT_LIBRARY.exists();
  }

  @AfterEach
  void tearDown() throws Exception {
    swapCacheDir(originalCacheDir);
    if (!libraryExisted) {
      FileUtils.deleteDirectory(DEFAULT_LIBRARY);
    }
  }

  @Test
  void tableImagesAreAvailableOnceTheTablesAreShownWithAnEmptyAssetCache() {
    var campaign = new Campaign();
    var missing = new ArrayList<String>();
    try (var mapTool = mockStatic(MapTool.class);
        var appSetup = mockStatic(AppSetup.class)) {
      // The images are unpacked, but the background search for them has not found any yet.
      appSetup
          .when(AppSetup::installDefaultTokens)
          .thenAnswer(
              invocation -> {
                FileUtil.unzip(
                    AppSetup.class.getClassLoader().getResource("default_images.zip"),
                    DEFAULT_LIBRARY);
                return null;
              });
      var tablePanel = mock(LookupTablePanel.class);
      doAnswer(
              invocation -> {
                for (var table : campaign.getLookupTableMap().values()) {
                  if (!AssetManager.hasAsset(table.getTableImage())) {
                    missing.add(table.getName());
                  }
                }
                return null;
              })
          .when(tablePanel)
          .refreshStructure();
      var frame = mock(MapToolFrame.class);
      when(frame.getLookupTablePanel()).thenReturn(tablePanel);
      mapTool.when(MapTool::getFrame).thenReturn(frame);
      mapTool.when(MapTool::getCampaign).thenReturn(campaign);
      mapTool.when(MapTool::serverCommand).thenReturn(mock(ServerCommand.class));

      ((AppActions.ClientAction) AppActions.ADD_DEFAULT_TABLES).execute(null);

      verify(tablePanel).refreshStructure();
    }

    assertFalse(campaign.getLookupTableMap().isEmpty());
    assertEquals(new ArrayList<>(), missing);
  }

  private static File swapCacheDir(File dir) throws ReflectiveOperationException {
    var field = AssetManager.class.getDeclaredField("cacheDir");
    field.setAccessible(true);
    var original = (File) field.get(null);
    field.set(null, dir);
    return original;
  }
}
