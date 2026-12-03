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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import net.rptools.lib.MD5Key;
import net.rptools.lib.io.PackedFile;
import net.rptools.maptool.client.MapTool;
import net.rptools.maptool.model.AssetManager;
import net.rptools.maptool.model.library.LibraryManager;
import net.rptools.maptool.model.library.addon.AddOnTestLibrary;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mockito;

/** Loading the add-ons stored in a campaign file. */
class AddOnCampaignLoadTest {
  @TempDir Path tempDir;

  private static byte[] addOn(String namespace, String events) throws IOException {
    var bytes = new ByteArrayOutputStream();
    try (var zip = new ZipOutputStream(bytes)) {
      zip.putNextEntry(new ZipEntry("library.json"));
      zip.write(
          "{\"name\": \"Test\", \"version\": \"1.0\", \"namespace\": \"%s\"}"
              .formatted(namespace)
              .getBytes(StandardCharsets.UTF_8));
      zip.putNextEntry(new ZipEntry("events.json"));
      zip.write(events.getBytes(StandardCharsets.UTF_8));
    }
    return bytes.toByteArray();
  }

  @Test
  void aRejectedAddOnDoesNotStopTheOthersFromLoading() throws Exception {
    var broken = AddOnTestLibrary.uniqueNamespace("campaignbroken");
    var good = AddOnTestLibrary.uniqueNamespace("campaigngood");
    var brokenData = addOn(broken, "{\"events\": [{\"name\": \"onInit\", \"js\": \"no.js\"}]}");
    var goodData = addOn(good, "{}");
    var brokenKey = new MD5Key(brokenData);
    var goodKey = new MD5Key(goodData);

    AssetManager.setUsePersistentCache(false);
    var libraryManager = new LibraryManager();
    try (var mocks = AddOnTestLibrary.mockMapTool(true);
        // Error dialogs are swallowed; everything else on MapTool behaves as usual.
        var mapTool =
            Mockito.mockStatic(
                MapTool.class,
                call ->
                    call.getMethod().getName().equals("showError") ? null : call.callRealMethod());
        var campaign = new PackedFile(tempDir.resolve("test.cmpgn").toFile())) {
      campaign.putFile(
          "libraries/libraries.json",
          "{\"libraries\": [{\"details\": {\"namespace\": \"%s\"}, \"md5Hash\": \"%s\"}, {\"details\": {\"namespace\": \"%s\"}, \"md5Hash\": \"%s\"}]}"
              .formatted(broken, brokenKey, good, goodKey)
              .getBytes(StandardCharsets.UTF_8));
      campaign.putFile("libraries/assets/" + brokenKey, brokenData);
      campaign.putFile("libraries/assets/" + goodKey, goodData);

      var load = PersistenceUtil.class.getDeclaredMethod("loadAddOnLibraries", PackedFile.class);
      load.setAccessible(true);
      load.invoke(null, campaign);

      assertFalse(libraryManager.addOnLibraryExists(broken));
      assertTrue(libraryManager.addOnLibraryExists(good));
      mapTool.verify(() -> MapTool.showError(anyString(), any(Throwable.class)));
    } finally {
      libraryManager.deregisterAddOnLibraryLocally(good);
      AssetManager.removeAsset(brokenKey);
      AssetManager.removeAsset(goodKey);
      AssetManager.setUsePersistentCache(true);
    }
  }
}
