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
package net.rptools.maptool.util;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import net.rptools.lib.io.PackedFile;
import net.rptools.maptool.model.Asset;
import net.rptools.maptool.model.AssetManager;
import net.rptools.maptool.model.gamedata.DataStoreManager;
import net.rptools.maptool.model.gamedata.data.DataValueFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

/** Asset-valued game data in a campaign file, loaded where its asset isn't otherwise known. */
@Timeout(20)
class GameDataAssetLoadTest {
  private static final String TYPE = "addon";
  private static final String NS = "net.example.game-data-asset-load-test";

  @TempDir Path tempDir;

  private Asset note;

  private static void invoke(String method, PackedFile file) throws Exception {
    var m = PersistenceUtil.class.getDeclaredMethod(method, PackedFile.class);
    m.setAccessible(true);
    m.invoke(null, file);
  }

  @AfterEach
  void cleanUp() {
    new DataStoreManager().getDefaultDataStore().clear();
    if (note != null) {
      AssetManager.removeAsset(note.getMD5Key());
    }
    AssetManager.setUsePersistentCache(true);
  }

  @Test
  void anAssetUsedOnlyByGameDataIsLoadedFromTheFile() throws Exception {
    var bytes =
        ("a note used by nothing but game data " + System.nanoTime())
            .getBytes(StandardCharsets.UTF_8);
    note = Asset.createTextAsset("note", bytes);
    AssetManager.setUsePersistentCache(false);
    AssetManager.putAsset(note);
    var store = new DataStoreManager().getDefaultDataStore();
    store.ensureNamespace(TYPE, NS).setProperty(DataValueFactory.fromAsset("note", note));

    try (var file = new PackedFile(tempDir.resolve("campaign.cmpgn").toFile())) {
      invoke("saveGameData", file);
      // As on another machine: no game data, and the asset is not held anywhere.
      store.clear();
      AssetManager.removeAsset(note.getMD5Key());

      invoke("loadGameData", file);
    }

    var value = store.getNamespace(TYPE, NS).orElseThrow().getProperty("note");
    assertArrayEquals(bytes, value.asAsset().getData());
  }
}
