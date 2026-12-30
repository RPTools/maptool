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
package net.rptools.lib.io;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.stream.Stream;
import net.rptools.maptool.model.Asset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** An asset read back from a packed file keeps the type it was written with. */
public class PackedFileAssetTypeTest {
  private static final String ASSET_DIR = "assets/";

  @TempDir Path tempDir;

  private static byte[] utf8(String s) {
    return s.getBytes(StandardCharsets.UTF_8);
  }

  static Stream<Arguments> assets() {
    return Stream.of(
        Arguments.of(Asset.createImageAsset("image", new BufferedImage(2, 2, 1))),
        Arguments.of(Asset.createTextAsset("text", utf8("plain text"))),
        Arguments.of(Asset.createJavaScriptAsset("script", utf8("var x = 1;"))),
        Arguments.of(Asset.createJsonAsset("data", utf8("{\"a\": 1}"))),
        Arguments.of(Asset.createMarkdownAsset("doc", utf8("# Title"))),
        Arguments.of(Asset.createCSSAsset("style", utf8("p { color: red; }"))),
        Arguments.of(Asset.createXMLAsset("xml", utf8("<a>1</a>"))),
        Arguments.of(Asset.createPDFAsset("handout", utf8("%PDF-1.4 probe"))));
  }

  /** Writes the asset the way the campaign saver does: its data, then its descriptor. */
  private File write(Asset asset) throws Exception {
    var path = tempDir.resolve(asset.getName() + ".cmpgn").toFile();
    try (var file = new PackedFile(path)) {
      file.getXStream().processAnnotations(Asset.class);
      file.putFile(ASSET_DIR + asset.getMD5Key() + "." + asset.getExtension(), asset.getData());
      file.putFile(ASSET_DIR + asset.getMD5Key(), asset);
      file.save();
    }
    return path;
  }

  private static Asset read(File path, String entry) throws Exception {
    try (var file = new PackedFile(path)) {
      file.getXStream().processAnnotations(Asset.class);
      return file.getAsset(ASSET_DIR + entry);
    }
  }

  @ParameterizedTest
  @MethodSource("assets")
  void anAssetKeepsItsType(Asset asset) throws Exception {
    var back = read(write(asset), asset.getMD5Key().toString());

    assertEquals(asset.getType(), back.getType());
    assertEquals(asset.getExtension(), back.getExtension());
    assertEquals(asset.getMD5Key(), back.getMD5Key());
    assertArrayEquals(asset.getData(), back.getData());
  }

  @Test
  void aDescriptorWithoutATypeIsReadAsAnImage() throws Exception {
    var image = Asset.createImageAsset("old", new BufferedImage(2, 2, 1));
    var path = tempDir.resolve("old.cmpgn").toFile();
    try (var file = new PackedFile(path)) {
      file.putFile(ASSET_DIR + image.getMD5Key() + ".png", image.getData());
      file.putFile(
          ASSET_DIR + image.getMD5Key(),
          utf8(
              "<net.rptools.maptool.model.Asset>\n  <id>\n    <id>"
                  + image.getMD5Key()
                  + "</id>\n  </id>\n  <name>old</name>\n  <extension>png</extension>\n"
                  + "</net.rptools.maptool.model.Asset>\n"));
      file.save();
    }

    var back = read(path, image.getMD5Key().toString());

    assertEquals(Asset.Type.IMAGE, back.getType());
    assertArrayEquals(image.getData(), back.getData());
  }
}
