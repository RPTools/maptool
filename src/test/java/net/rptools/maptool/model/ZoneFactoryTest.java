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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.ThreadLocalRandom;
import javax.imageio.ImageIO;
import net.rptools.lib.MD5Key;
import net.rptools.maptool.client.AppUtil;
import net.rptools.maptool.model.drawing.DrawableTexturePaint;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The default background texture of a new map. */
public class ZoneFactoryTest {
  private Path grass;
  private byte[] originalGrass;
  private MD5Key textureId;

  @BeforeEach
  void setUp() throws Exception {
    grass = AppUtil.getAppHome("resource/Default/Textures").toPath().resolve("Grass.png");
    originalGrass = Files.exists(grass) ? Files.readAllBytes(grass) : null;
    resetDefaultTexture();
    AssetManager.setUsePersistentCache(false);
  }

  @AfterEach
  void cleanUp() throws Exception {
    if (originalGrass != null) {
      Files.write(grass, originalGrass);
    } else {
      Files.deleteIfExists(grass);
    }
    if (textureId != null) {
      AssetManager.removeAsset(textureId);
    }
    resetDefaultTexture();
    AssetManager.setUsePersistentCache(true);
  }

  @Test
  void aNewMapGetsTheTextureFromItsFileWithoutAskingTheServer() throws Exception {
    // A texture that no asset cache or image index has seen, as on a fresh install. There is no
    // server in a unit test, so a request for the asset would never be answered.
    var bytes = uniquePng();
    Files.write(grass, bytes);
    textureId = Asset.createImageAsset("Grass", bytes).getMD5Key();

    var zone = assertTimeoutPreemptively(Duration.ofSeconds(20), ZoneFactory::createZone);

    var paint = assertInstanceOf(DrawableTexturePaint.class, zone.getBackgroundPaint());
    assertEquals(textureId, paint.getAssetId());
  }

  private static byte[] uniquePng() throws IOException {
    var image = new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB);
    var random = ThreadLocalRandom.current();
    for (int x = 0; x < 2; x++) {
      for (int y = 0; y < 2; y++) {
        image.setRGB(x, y, random.nextInt(0x1000000));
      }
    }
    var out = new ByteArrayOutputStream();
    ImageIO.write(image, "png", out);
    return out.toByteArray();
  }

  private static void resetDefaultTexture() throws ReflectiveOperationException {
    var field = ZoneFactory.class.getDeclaredField("defaultImageId");
    field.setAccessible(true);
    field.set(null, null);
  }
}
