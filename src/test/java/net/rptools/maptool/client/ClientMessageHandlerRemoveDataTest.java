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
package net.rptools.maptool.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.util.Set;
import java.util.stream.Collectors;
import net.rptools.maptool.model.gamedata.DataStoreManager;
import net.rptools.maptool.model.gamedata.data.DataValueFactory;
import net.rptools.maptool.model.library.addon.AddOnTestLibrary;
import net.rptools.maptool.server.proto.Message;
import net.rptools.maptool.server.proto.RemoveDataMsg;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/** A removal the server sends is applied here and not sent back. */
class ClientMessageHandlerRemoveDataTest {
  @Test
  void aRemovalFromTheServerIsAppliedWithoutBeingSentBack() {
    String type = "campaign";
    String namespace = AddOnTestLibrary.uniqueNamespace("removedata");
    try (var mocks = AddOnTestLibrary.mockMapTool(true)) {
      var store = new DataStoreManager().getDefaultDataStoreForRemoteUpdate();
      store.ensureNamespace(type, namespace).setProperty(DataValueFactory.fromString("a", "1"));

      var msg =
          Message.newBuilder()
              .setRemoveDataMsg(
                  RemoveDataMsg.newBuilder().setType(type).setNamespace(namespace).setName("a"))
              .build();
      new ClientMessageHandler(Mockito.mock(MapToolClient.class))
          .handleMessage("server", msg.toByteArray());

      assertEquals(
          Set.of(),
          store.getNamespace(type, namespace).orElseThrow().getProperties().stream()
              .map(v -> v.getName())
              .collect(Collectors.toSet()));
      verify(mocks.serverCommand(), never()).removeData(any(), any(), any());
    }
  }
}
