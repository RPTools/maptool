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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.rptools.lib.MD5Key;
import net.rptools.maptool.model.Asset;
import net.rptools.maptool.model.AssetManager;
import net.rptools.maptool.model.Campaign;
import net.rptools.maptool.model.player.PlayerDatabaseFactory;
import net.rptools.maptool.server.proto.GetAssetMsg;
import net.rptools.maptool.server.proto.Message;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/** What the server sends a client that asks for an asset. */
@Timeout(30)
class ServerMessageHandlerGetAssetTest {
  /** A server that keeps what it would send instead of sending it. */
  private static final class RecordingServer extends MapToolServer {
    final List<Message> sent = new ArrayList<>();

    RecordingServer() {
      super(
          "test",
          new Campaign(),
          null,
          false,
          new ServerPolicy(),
          PlayerDatabaseFactory.getDefaultPlayerDatabase("player", "gm"));
    }

    @Override
    public void sendMessage(String id, Message message) {
      sent.add(message);
    }

    @Override
    public void sendMessage(String id, Object channel, Message message) {
      sent.add(message);
    }
  }

  private RecordingServer server;
  private ServerMessageHandler handler;

  @BeforeEach
  void setUp() {
    server = new RecordingServer();
    handler = new ServerMessageHandler(server);
  }

  private void ask(MD5Key id) {
    var msg =
        Message.newBuilder().setGetAssetMsg(GetAssetMsg.newBuilder().setAssetId(id.toString()));
    handler.handleMessage("another-client", msg.build().toByteArray());
  }

  @Test
  void anAssetHeldInMemoryButNotYetInTheCacheIsSentFromMemory() throws Exception {
    byte[] data = ("not yet cached " + UUID.randomUUID()).getBytes(StandardCharsets.UTF_8);
    Asset asset = Asset.createAssetDetectType("not-yet-cached", data);
    AssetManager.putAsset(asset);
    // The cache file is written in the background. Wait for it, then remove it, which leaves the
    // asset as it is in the moment after it was added: in memory, with no cache file yet.
    var cacheFile = AssetManager.getAssetCacheFile(asset.getMD5Key());
    for (int i = 0; i < 200 && !cacheFile.exists(); i++) {
      Thread.sleep(50);
    }
    Files.deleteIfExists(cacheFile.toPath());

    ask(asset.getMD5Key());

    assertEquals(1, server.sent.size());
    var sent = server.sent.get(0);
    assertTrue(sent.hasPutAssetMsg());
    assertEquals(asset.getMD5Key().toString(), sent.getPutAssetMsg().getAsset().getMd5Key());
    assertArrayEquals(data, sent.getPutAssetMsg().getAsset().getData().toByteArray());
  }

  @Test
  void anUnknownAssetIsStillSentAsAnEmptyBrokenImage() {
    var unknown = new MD5Key(("unknown " + UUID.randomUUID()).getBytes(StandardCharsets.UTF_8));

    ask(unknown);

    assertEquals(1, server.sent.size());
    var sent = server.sent.get(0);
    assertTrue(sent.hasPutAssetMsg());
    assertEquals(unknown.toString(), sent.getPutAssetMsg().getAsset().getMd5Key());
    assertEquals(0, sent.getPutAssetMsg().getAsset().getData().size());
  }
}
