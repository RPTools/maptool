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
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.protobuf.BoolValue;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import net.rptools.maptool.model.Campaign;
import net.rptools.maptool.model.GUID;
import net.rptools.maptool.model.ModelThread;
import net.rptools.maptool.model.ModelThreadTestAccess;
import net.rptools.maptool.model.player.PlayerDatabaseFactory;
import net.rptools.maptool.server.proto.ExposePcAreaMsg;
import net.rptools.maptool.server.proto.Message;
import net.rptools.maptool.server.proto.SetServerPolicyMsg;
import net.rptools.maptool.server.proto.UpdateInitiativeMsg;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * The server handles messages without a window: on a dedicated model thread, with no frame, none of
 * its tasks fails.
 */
@Timeout(30)
public class ServerMessageHandlerWithoutWindowTest {
  private final List<String> failures = new CopyOnWriteArrayList<>();
  private AbstractAppender appender;

  @BeforeEach
  void captureModelThreadFailures() {
    appender =
        new AbstractAppender("model-thread-failures", null, null, true, Property.EMPTY_ARRAY) {
          @Override
          public void append(LogEvent event) {
            if (event.getLoggerName().equals(ModelThread.class.getName())
                && event.getLevel().isMoreSpecificThan(Level.ERROR)) {
              var thrown = event.getThrown();
              failures.add(
                  thrown == null ? event.getMessage().getFormattedMessage() : thrown.toString());
            }
          }
        };
    appender.start();
    var context = (LoggerContext) LogManager.getContext(false);
    context.getConfiguration().getRootLogger().addAppender(appender, Level.ERROR, null);
    context.updateLoggers();
  }

  @AfterEach
  void cleanUp() throws Exception {
    var context = (LoggerContext) LogManager.getContext(false);
    context.getConfiguration().getRootLogger().removeAppender(appender.getName());
    context.updateLoggers();
    appender.stop();
    ModelThreadTestAccess.useEventDispatchThread();
  }

  @Test
  void policyOwnerPermissionAndPcAreaMessagesNeedNoWindow() throws Exception {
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

    var policy = new ServerPolicy();
    policy.setIsMovementLocked(true);
    send(
        handler,
        Message.newBuilder()
            .setSetServerPolicyMsg(SetServerPolicyMsg.newBuilder().setPolicy(policy.toDto())));
    send(
        handler,
        Message.newBuilder()
            .setUpdateInitiativeMsg(
                UpdateInitiativeMsg.newBuilder().setOwnerPermission(BoolValue.of(true))));
    send(
        handler,
        Message.newBuilder()
            .setExposePcAreaMsg(ExposePcAreaMsg.newBuilder().setZoneGuid(new GUID().toString())));

    // Everything queued on the model thread before this has run once it returns.
    assertTrue(ModelThread.invokeAndWait(() -> server.getPolicy().isMovementLocked()));
    assertEquals(List.of(), failures);
  }

  private static void send(ServerMessageHandler handler, Message.Builder msg) {
    handler.handleMessage("another-client", msg.build().toByteArray());
  }
}
