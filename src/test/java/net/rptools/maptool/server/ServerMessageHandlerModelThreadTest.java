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
import static org.junit.jupiter.api.Assertions.assertNotNull;

import com.google.common.eventbus.Subscribe;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import net.rptools.maptool.events.MapToolEventBus;
import net.rptools.maptool.model.Campaign;
import net.rptools.maptool.model.Label;
import net.rptools.maptool.model.ModelThread;
import net.rptools.maptool.model.ModelThreadTestAccess;
import net.rptools.maptool.model.Zone;
import net.rptools.maptool.model.ZoneFactory;
import net.rptools.maptool.model.player.PlayerDatabaseFactory;
import net.rptools.maptool.model.zones.LabelRemoved;
import net.rptools.maptool.model.zones.ZoneAdded;
import net.rptools.maptool.server.proto.Message;
import net.rptools.maptool.server.proto.PutZoneMsg;
import net.rptools.maptool.server.proto.RemoveLabelMsg;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/** The server applies a message to its copy of the campaign on the model thread. */
@Timeout(30)
public class ServerMessageHandlerModelThreadTest {
  private Object subscriber;

  @AfterEach
  void cleanUp() throws Exception {
    if (subscriber != null) {
      new MapToolEventBus().getMainEventBus().unregister(subscriber);
    }
    ModelThreadTestAccess.useEventDispatchThread();
  }

  @Test
  void aNewMapIsAppliedOnTheDedicatedModelThread() throws Exception {
    ModelThread.useDedicatedThread();
    var server =
        new MapToolServer(
            "test",
            new Campaign(),
            null,
            false,
            new ServerPolicy(),
            PlayerDatabaseFactory.getDefaultPlayerDatabase("player", "gm"));
    var handler = new ServerMessageHandler(server);

    var addedOn = new CompletableFuture<String>();
    subscriber =
        new Object() {
          @Subscribe
          void zoneAdded(ZoneAdded e) {
            addedOn.complete(Thread.currentThread().getName());
          }
        };
    new MapToolEventBus().getMainEventBus().register(subscriber);

    Zone zone = ZoneFactory.createZone();
    var msg =
        Message.newBuilder().setPutZoneMsg(PutZoneMsg.newBuilder().setZone(zone.toDto())).build();
    handler.handleMessage("another-client", msg.toByteArray());

    assertEquals(ModelThread.THREAD_NAME, addedOn.get(10, TimeUnit.SECONDS));
    assertNotNull(ModelThread.invokeAndWait(() -> server.getCampaign().getZone(zone.getId())));
  }

  @Test
  void aRemovedLabelIsAppliedOnTheDedicatedModelThread() throws Exception {
    Zone zone = ZoneFactory.createZone();
    Label label = new Label("probe", 10, 20);
    zone.putLabel(label);
    var campaign = new Campaign();
    campaign.putZone(zone);
    ModelThread.useDedicatedThread();
    var server =
        new MapToolServer(
            "test",
            campaign,
            null,
            false,
            new ServerPolicy(),
            PlayerDatabaseFactory.getDefaultPlayerDatabase("player", "gm"));
    var handler = new ServerMessageHandler(server);

    var removedOn = new CompletableFuture<String>();
    subscriber =
        new Object() {
          @Subscribe
          void labelRemoved(LabelRemoved e) {
            removedOn.complete(Thread.currentThread().getName());
          }
        };
    new MapToolEventBus().getMainEventBus().register(subscriber);

    var msg =
        Message.newBuilder()
            .setRemoveLabelMsg(
                RemoveLabelMsg.newBuilder()
                    .setZoneGuid(zone.getId().toString())
                    .setLabelGuid(label.getId().toString()))
            .build();
    handler.handleMessage("another-client", msg.toByteArray());

    assertEquals(ModelThread.THREAD_NAME, removedOn.get(10, TimeUnit.SECONDS));
  }
}
