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
package net.rptools.maptool.server;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.rptools.lib.MD5Key;
import net.rptools.maptool.common.MapToolConstants;
import net.rptools.maptool.model.Asset;
import net.rptools.maptool.model.AssetManager;
import net.rptools.maptool.server.proto.AssetDtoType;
import net.rptools.maptool.server.proto.GetAssetMsg;
import net.rptools.maptool.server.proto.Message;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The server answers a request for an asset that isn't in the cache directory yet. */
public class ServerMessageHandlerGetAssetTest {
  private MapToolServer server;
  private ServerMessageHandler handler;
  private MD5Key assetId;

  @BeforeEach
  void setUp() {
    AssetManager.clearCache();

    server = mock(MapToolServer.class);
    handler = new ServerMessageHandler(server);
  }

  @AfterEach
  void cleanUp() {
    if (assetId != null) {
      AssetManager.removeAsset(assetId);
    }
    AssetManager.setUsePersistentCache(true);
  }

  @Test
  void anAssetInTheCacheIsSentViaAssetProducer() {
    AssetManager.setUsePersistentCache(true);
    var data = ("add-on " + UUID.randomUUID()).getBytes(StandardCharsets.UTF_8);
    var asset = Asset.createAsset("probe", data, Asset.Type.MTLIB);
    assetId = asset.getMD5Key();
    AssetManager.putAsset(asset);

    var assetFile = AssetManager.getAssetCacheFile(assetId);
    waitFor(assetFile::exists, 5000);

    requestAsset(assetId);

    verify(server)
        .sendMessage(
            eq("another-client"),
            eq(MapToolConstants.Channel.IMAGE),
            assertArg(
                msg -> {
                  assertTrue(msg.hasStartAssetTransferMsg());

                  var headerDto = msg.getStartAssetTransferMsg().getHeader();
                  assertEquals(assetId.toString(), headerDto.getId());
                  assertEquals(asset.getName(), headerDto.getName());
                  // assertEquals("mtlib", assetDto.getExtension());
                  // assertEquals(AssetDtoType.MTLIB, assetDto.getType());
                  assertEquals(data.length, headerDto.getSize());
                }));

    verify(server)
        .addAssetProducer(
            eq("another-client"),
            assertArg(
                producer -> {
                  assertEquals(assetId, producer.getHeader().id());
                  assertEquals(asset.getName(), producer.getHeader().name());
                  // assertEquals("mtlib", assetDto.getExtension());
                  // assertEquals(AssetDtoType.MTLIB, assetDto.getType());
                  assertEquals(data.length, producer.getHeader().size());
                }));
  }

  @Test
  void anAssetHeldInMemorySkipsTheMissingCacheFile() {
    // Keep the asset out of the cache directory, as it is on the host until the background
    // write has finished.
    AssetManager.setUsePersistentCache(false);
    var data = ("add-on " + UUID.randomUUID()).getBytes(StandardCharsets.UTF_8);
    var asset = Asset.createAsset("probe", data, Asset.Type.MTLIB);
    assetId = asset.getMD5Key();
    AssetManager.putAsset(asset);
    assertFalse(AssetManager.getAssetCacheFile(assetId).exists());

    requestAsset(assetId);

    verify(server)
        .sendMessage(
            eq("another-client"),
            assertArg(
                msg -> {
                  assertTrue(msg.hasPutAssetMsg());
                  assertTrue(msg.getPutAssetMsg().hasAsset());

                  var assetDto = msg.getPutAssetMsg().getAsset();
                  assertEquals(assetId.toString(), assetDto.getMd5Key());
                  assertEquals("probe", assetDto.getName());
                  assertEquals("mtlib", assetDto.getExtension());
                  assertEquals(AssetDtoType.MTLIB, assetDto.getType());
                  assertArrayEquals(data, assetDto.getData().toByteArray());
                }));
  }

  @Test
  void anUnknownAssetGetsTheBrokenImage() {
    var unknown = new MD5Key(("missing " + UUID.randomUUID()).getBytes(StandardCharsets.UTF_8));

    requestAsset(unknown);

    verify(server)
        .sendMessage(
            eq("another-client"),
            assertArg(
                msg -> {
                  assertTrue(msg.hasPutAssetMsg());
                  assertTrue(msg.getPutAssetMsg().hasAsset());

                  var assetDto = msg.getPutAssetMsg().getAsset();
                  assertEquals(unknown.toString(), assetDto.getMd5Key());
                  assertEquals("broken", assetDto.getName());
                  assertEquals(".png", assetDto.getExtension());
                  assertEquals(AssetDtoType.IMAGE, assetDto.getType());
                  assertEquals(0, assetDto.getData().size());
                }));
  }

  private void requestAsset(MD5Key id) {
    var msg = GetAssetMsg.newBuilder().setAssetId(id.toString());
    handler.handleMessage(
        "another-client", Message.newBuilder().setGetAssetMsg(msg).build().toByteArray());
  }

  private static void waitFor(BooleanSupplier condition, long timeoutMs) {
    long deadline = System.currentTimeMillis() + timeoutMs;
    while (!condition.getAsBoolean()) {
      if (System.currentTimeMillis() > deadline) {
        fail("Condition timed out after " + timeoutMs + "ms");
      }
      try {
        Thread.sleep(20);
      } catch (InterruptedException e) {
        return;
      }
    }
  }
}
