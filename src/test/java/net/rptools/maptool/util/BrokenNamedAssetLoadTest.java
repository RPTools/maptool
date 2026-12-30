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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import javax.imageio.ImageIO;
import net.rptools.lib.MD5Key;
import net.rptools.lib.io.PackedFile;
import net.rptools.maptool.model.Asset;
import net.rptools.maptool.model.AssetManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** An asset named "broken" in a campaign file is only skipped if it is the empty placeholder. */
public class BrokenNamedAssetLoadTest {
  @TempDir Path tempDir;

  private MD5Key id;

  @BeforeEach
  void setUp() {
    AssetManager.setUsePersistentCache(false);
  }

  @AfterEach
  void cleanUp() {
    if (id != null) {
      AssetManager.removeAsset(id);
    }
    AssetManager.setUsePersistentCache(true);
  }

  private static void loadAssets(Collection<MD5Key> ids, PackedFile file) throws Exception {
    var m =
        PersistenceUtil.class.getDeclaredMethod("loadAssets", Collection.class, PackedFile.class);
    m.setAccessible(true);
    m.invoke(null, ids, file);
  }

  /** Writes the asset's data and descriptor the way the campaign saver does. */
  private static void write(PackedFile file, Asset asset, byte[] data) throws Exception {
    file.getXStream().processAnnotations(Asset.class);
    file.putFile("assets/" + asset.getMD5Key() + "." + asset.getExtension(), data);
    file.putFile("assets/" + asset.getMD5Key(), asset);
  }

  private static byte[] uniquePng() throws Exception {
    var image = new BufferedImage(3, 3, BufferedImage.TYPE_INT_RGB);
    var random = ThreadLocalRandom.current();
    for (int x = 0; x < 3; x++) {
      for (int y = 0; y < 3; y++) {
        image.setRGB(x, y, random.nextInt(0x1000000));
      }
    }
    var out = new ByteArrayOutputStream();
    ImageIO.write(image, "png", out);
    return out.toByteArray();
  }

  @Test
  void anImageThatIsNamedBrokenIsRestored() throws Exception {
    // Like the icon of a "Broken" condition, saved from a file called broken.png.
    var bytes = uniquePng();
    var icon = Asset.createImageAsset("broken", bytes);
    id = icon.getMD5Key();
    try (var file = new PackedFile(tempDir.resolve("campaign.cmpgn").toFile())) {
      write(file, icon, bytes);
      file.save();
    }

    try (var file = new PackedFile(tempDir.resolve("campaign.cmpgn").toFile())) {
      loadAssets(List.of(id), file);
    }

    var restored = AssetManager.getAsset(id);
    assertNotNull(restored);
    assertArrayEquals(bytes, restored.getData());
  }

  @Test
  void theEmptyPlaceholderIsStillSkipped() throws Exception {
    id = new MD5Key(uniquePng());
    var placeholder = Asset.createBrokenImageAsset(id);
    try (var file = new PackedFile(tempDir.resolve("campaign.cmpgn").toFile())) {
      write(file, placeholder, new byte[0]);
      file.save();
    }

    try (var file = new PackedFile(tempDir.resolve("campaign.cmpgn").toFile())) {
      loadAssets(List.of(id), file);
    }

    assertFalse(AssetManager.hasAsset(id));
  }
}
