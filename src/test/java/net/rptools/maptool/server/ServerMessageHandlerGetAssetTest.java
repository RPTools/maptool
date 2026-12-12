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

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import net.rptools.lib.MD5Key;
import net.rptools.maptool.model.Asset;
import net.rptools.maptool.model.AssetManager;
import net.rptools.maptool.model.Campaign;
import net.rptools.maptool.model.player.PlayerDatabaseFactory;
import net.rptools.maptool.server.proto.GetAssetMsg;
import net.rptools.maptool.server.proto.Message;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The server answers a request for an asset that isn't in the cache directory yet. */
public class ServerMessageHandlerGetAssetTest {
  private final List<Message> sent = new CopyOnWriteArrayList<>();
  private ServerMessageHandler handler;
  private MD5Key assetId;

  @BeforeEach
  void setUp() {
    var server =
        new MapToolServer(
            "test",
            new Campaign(),
            null,
            false,
            new ServerPolicy(),
            PlayerDatabaseFactory.getDefaultPlayerDatabase("player", "gm")) {
          @Override
          public void sendMessage(String id, Message message) {
            sent.add(message);
          }

          @Override
          public void sendMessage(String id, Object channel, Message message) {
            sent.add(message);
          }
        };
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

    assertEquals(1, sent.size());
    var reply = sent.get(0);
    assertEquals(Message.MessageTypeCase.PUT_ASSET_MSG, reply.getMessageTypeCase());
    var dto = reply.getPutAssetMsg().getAsset();
    assertEquals(assetId.toString(), dto.getMd5Key());
    assertArrayEquals(data, dto.getData().toByteArray());
    assertEquals("probe", dto.getName());
  }

  @Test
  void anUnknownAssetGetsTheBrokenImage() {
    var unknown = new MD5Key(("missing " + UUID.randomUUID()).getBytes(StandardCharsets.UTF_8));

    requestAsset(unknown);

    assertEquals(1, sent.size());
    var reply = sent.get(0);
    assertEquals(Message.MessageTypeCase.PUT_ASSET_MSG, reply.getMessageTypeCase());
    var dto = reply.getPutAssetMsg().getAsset();
    assertEquals(unknown.toString(), dto.getMd5Key());
    assertEquals(0, dto.getData().size());
  }

  private void requestAsset(MD5Key id) {
    var msg = GetAssetMsg.newBuilder().setAssetId(id.toString());
    handler.handleMessage(
        "another-client", Message.newBuilder().setGetAssetMsg(msg).build().toByteArray());
  }
}
