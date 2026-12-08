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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.List;
import net.rptools.maptool.model.Campaign;
import net.rptools.maptool.model.gamedata.DataStoreManager;
import net.rptools.maptool.model.gamedata.proto.DataStoreDto;
import net.rptools.maptool.model.gamedata.proto.GameDataDto;
import net.rptools.maptool.model.gamedata.proto.GameDataValueDto;
import net.rptools.maptool.model.player.PlayerDatabaseFactory;
import net.rptools.maptool.server.proto.Message;
import net.rptools.maptool.server.proto.RemoveDataMsg;
import net.rptools.maptool.server.proto.RemoveDataNamespaceMsg;
import net.rptools.maptool.server.proto.RemoveDataStoreMsg;
import net.rptools.maptool.server.proto.UpdateDataMsg;
import net.rptools.maptool.server.proto.UpdateDataNamespaceMsg;
import net.rptools.maptool.server.proto.UpdateDataStoreMsg;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * Game data a client sends reaches the server's own copy, which is what joining players get, and
 * leaves this process's client store alone.
 */
@Timeout(30)
class ServerMessageHandlerGameDataTest {
  private static final String TYPE = "addon";
  private static final String NS = "net.example.server-game-data-test";

  private MapToolServer server;
  private ServerMessageHandler handler;

  @BeforeEach
  void setUp() {
    server =
        new MapToolServer(
            "test",
            new Campaign(),
            null,
            false,
            new ServerPolicy(),
            PlayerDatabaseFactory.getDefaultPlayerDatabase("player", "gm"));
    handler = new ServerMessageHandler(server);
  }

  private void send(Message.Builder msg) {
    handler.handleMessage("another-client", msg.build().toByteArray());
  }

  private static GameDataValueDto string(String name, String value) {
    return GameDataValueDto.newBuilder().setName(name).setStringValue(value).build();
  }

  private List<String> values() {
    var out = new java.util.ArrayList<String>();
    for (var ns : server.getGameData().toDto().getDataList()) {
      for (var v : ns.getValuesList()) {
        out.add(ns.getNamespace() + " " + v.getName() + "=" + v.getStringValue());
      }
      if (ns.getValuesCount() == 0) {
        out.add(ns.getNamespace() + " (no values)");
      }
    }
    java.util.Collections.sort(out);
    return out;
  }

  @Test
  void eachGameDataMessageUpdatesTheServersCopy() {
    send(
        Message.newBuilder()
            .setUpdateDataStoreMsg(
                UpdateDataStoreMsg.newBuilder()
                    .setStore(
                        DataStoreDto.newBuilder()
                            .addData(
                                GameDataDto.newBuilder()
                                    .setType(TYPE)
                                    .setNamespace(NS)
                                    .addValues(string("a", "1"))))));
    assertEquals(List.of(NS + " a=1"), values());

    send(
        Message.newBuilder()
            .setUpdateDataNamespaceMsg(
                UpdateDataNamespaceMsg.newBuilder()
                    .setData(
                        GameDataDto.newBuilder()
                            .setType(TYPE)
                            .setNamespace(NS)
                            .addValues(string("b", "2")))));
    assertEquals(List.of(NS + " a=1", NS + " b=2"), values());

    send(
        Message.newBuilder()
            .setUpdateDataMsg(
                UpdateDataMsg.newBuilder()
                    .setType(TYPE)
                    .setNamespace(NS)
                    .setValue(string("a", "3"))));
    assertEquals(List.of(NS + " a=3", NS + " b=2"), values());

    send(
        Message.newBuilder()
            .setRemoveDataMsg(
                RemoveDataMsg.newBuilder().setType(TYPE).setNamespace(NS).setName("b")));
    assertEquals(List.of(NS + " a=3"), values());

    send(
        Message.newBuilder()
            .setRemoveDataNamespaceMsg(
                RemoveDataNamespaceMsg.newBuilder().setType(TYPE).setNamespace(NS)));
    assertEquals(List.of(NS + " (no values)"), values());

    send(Message.newBuilder().setRemoveDataStoreMsg(RemoveDataStoreMsg.newBuilder()));
    assertEquals(List.of(), values());
  }

  @Test
  void theClientStoreInThisProcessIsNotTouched() {
    send(
        Message.newBuilder()
            .setUpdateDataNamespaceMsg(
                UpdateDataNamespaceMsg.newBuilder()
                    .setData(
                        GameDataDto.newBuilder()
                            .setType(TYPE)
                            .setNamespace(NS)
                            .addValues(string("a", "1")))));

    assertFalse(
        new DataStoreManager()
            .getDefaultDataStoreForRemoteUpdate()
            .hasPropertyNamespace(TYPE, NS)
            .join());
  }
}
