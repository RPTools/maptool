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
import net.rptools.maptool.model.library.LibraryManager;
import net.rptools.maptool.model.player.PlayerDatabaseFactory;
import net.rptools.maptool.server.proto.AddAddOnLibraryMsg;
import net.rptools.maptool.server.proto.Message;
import net.rptools.maptool.server.proto.RemoveAddOnLibraryMsg;
import net.rptools.maptool.server.proto.RemoveAllAddOnLibrariesMsg;
import net.rptools.maptool.server.proto.TransferableAddOnLibraryDto;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * Add-on libraries a client sends reach the server's own list, which is what joining players get,
 * and are not registered in this process.
 */
@Timeout(30)
class ServerMessageHandlerAddOnTest {
  private static final String NS_ONE = "net.example.server-add-on-test.one";
  private static final String NS_TWO = "net.example.server-add-on-test.two";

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

  private static TransferableAddOnLibraryDto addOn(String namespace, String key) {
    return TransferableAddOnLibraryDto.newBuilder()
        .setNamespace(namespace)
        .setVersion("1.0")
        .setAssetKey(key)
        .build();
  }

  private List<String> namespaces() {
    return server.getAddOnLibraries().toDto().getLibrariesList().stream()
        .map(e -> e.getDetails().getNamespace())
        .toList();
  }

  @Test
  void eachAddOnMessageUpdatesTheServersList() {
    send(
        Message.newBuilder()
            .setAddAddOnLibraryMsg(
                AddAddOnLibraryMsg.newBuilder()
                    .addAddOns(addOn(NS_ONE, "key1"))
                    .addAddOns(addOn(NS_TWO, "key2"))));
    assertEquals(List.of(NS_ONE, NS_TWO), namespaces());

    send(
        Message.newBuilder()
            .setRemoveAddOnLibraryMsg(RemoveAddOnLibraryMsg.newBuilder().addNamespaces(NS_ONE)));
    assertEquals(List.of(NS_TWO), namespaces());

    send(
        Message.newBuilder()
            .setRemoveAllAddOnLibrariesMsg(RemoveAllAddOnLibrariesMsg.newBuilder()));
    assertEquals(List.of(), namespaces());
  }

  @Test
  void addOnsAreNotRegisteredInThisProcess() {
    send(
        Message.newBuilder()
            .setAddAddOnLibraryMsg(
                AddAddOnLibraryMsg.newBuilder().addAddOns(addOn(NS_ONE, "key1"))));

    assertFalse(
        new LibraryManager()
            .addOnLibrariesToDto().join().getLibrariesList().stream()
                .anyMatch(e -> e.getDetails().getNamespace().equals(NS_ONE)));
  }
}
