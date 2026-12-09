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

import java.awt.EventQueue;
import java.io.IOException;
import java.security.NoSuchAlgorithmException;
import java.security.spec.InvalidKeySpecException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import javax.annotation.Nullable;
import net.rptools.clientserver.simple.connection.Connection;
import net.rptools.lib.cipher.PublicPrivateKeyStore;
import net.rptools.maptool.client.events.PlayerConnected;
import net.rptools.maptool.client.events.PlayerDisconnected;
import net.rptools.maptool.events.MapToolEventBus;
import net.rptools.maptool.language.I18N;
import net.rptools.maptool.model.Campaign;
import net.rptools.maptool.model.CampaignFactory;
import net.rptools.maptool.model.Zone;
import net.rptools.maptool.model.campaign.CampaignManager;
import net.rptools.maptool.model.player.LocalPlayer;
import net.rptools.maptool.model.player.Player;
import net.rptools.maptool.model.player.PlayerDatabase;
import net.rptools.maptool.model.player.PlayerDatabaseFactory;
import net.rptools.maptool.server.ClientHandshake;
import net.rptools.maptool.server.MapToolServer;
import net.rptools.maptool.server.ServerCommand;
import net.rptools.maptool.server.ServerPolicy;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * The client side of a client-server channel.
 *
 * <p>This has nothing to do with the GUI, but represents those parts of the client that are needed
 * to interact with a server. Most of this used to exist as global state in {@link
 * net.rptools.maptool.client.MapTool} and elsewhere.
 */
public class MapToolClient {
  private static final Logger log = LogManager.getLogger(MapToolClient.class);
  private static final ScheduledExecutorService periodTaskExecutor =
      Executors.newSingleThreadScheduledExecutor();
  private static final long HEARTBEAT_SECONDS = 20;

  public enum State {
    New,
    Started,
    Connected,
    Closed
  }

  private final MapToolServer localServer;
  private final LocalPlayer player;
  private final PlayerDatabase playerDatabase;

  /** Case-insensitive ordered set of player names. */
  private final List<Player> playerList;

  private final MapToolConnection conn;
  private Campaign campaign;
  private ServerPolicy serverPolicy;
  private final ServerCommandClientImpl serverCommand;
  private State currentState = State.New;

  private @Nullable ScheduledFuture<?> heartBeatHandle;

  /**
   * Who this client is speaking and acting as. Held here rather than in the chat panel so that it
   * exists without a UI; see {@link ImpersonationState}.
   */
  private final ImpersonationState impersonation = new ImpersonationState();

  private MapToolClient(
      @Nullable MapToolServer localServer,
      Campaign campaign,
      LocalPlayer player,
      Connection connection,
      ServerPolicy policy,
      PlayerDatabase playerDatabase,
      PublicPrivateKeyStore keyStore) {
    this.localServer = localServer;
    this.campaign = campaign;
    this.player = player;
    this.playerDatabase = playerDatabase;
    this.playerList = new ArrayList<>();
    this.serverPolicy = new ServerPolicy(policy);

    ClientHandshake handshake = null;
    if (localServer == null) {
      handshake = new ClientHandshake(this, connection, keyStore);
    }

    this.conn = new MapToolConnection(connection, player, handshake);

    this.serverCommand = new ServerCommandClientImpl(this);

    this.conn.addDisconnectHandler(this::onDisconnect);
    this.conn.onCompleted(
        (success) -> {
          if (!success) {
            // Failed handshake. Disconnect from the server, but treat it as unexpected.
            this.conn.close();
            return;
          }

          if (transitionToState(State.Started, State.Connected)) {
            serverCommand.start();
            this.conn.addMessageHandler(new ClientMessageHandler(this));
          }
        });
  }

  /** Creates a client for a local server, whether personal or hosted. */
  public MapToolClient(
      MapToolServer localServer,
      Campaign campaign,
      LocalPlayer player,
      Connection connection,
      PublicPrivateKeyStore keyStore) {
    this(
        localServer,
        campaign,
        player,
        connection,
        localServer.getPolicy(),
        localServer.getPlayerDatabase(),
        keyStore);
  }

  /**
   * Creates a client for use with a remote hosted server.
   *
   * @param player The player connecting to the server.
   */
  public MapToolClient(LocalPlayer player, Connection connection, PublicPrivateKeyStore keyStore) {
    this(
        null,
        new Campaign(),
        player,
        connection,
        new ServerPolicy(),
        PlayerDatabaseFactory.getLocalPlayerDatabase(player),
        keyStore);
  }

  /**
   * Transition from any state except {@code newState} to {@code newState}.
   *
   * @param newState The new state to set.
   */
  private boolean transitionToState(State newState) {
    if (currentState == newState) {
      log.warn(
          "Failed to transition to state {} because that is already the current state", newState);
      return false;
    } else {
      currentState = newState;
      return true;
    }
  }

  /**
   * Transition from {@code expectedState} to {@code newState}.
   *
   * @param expectedState The state to transition from
   * @param newState The new state to set.
   */
  private boolean transitionToState(State expectedState, State newState) {
    if (currentState != expectedState) {
      log.warn(
          "Failed to transition from state {} to state {} because the current state is actually {}",
          expectedState,
          newState,
          currentState);
      return false;
    } else {
      currentState = newState;
      return true;
    }
  }

  public State getState() {
    return currentState;
  }

  public void start() throws IOException {
    if (transitionToState(State.New, State.Started)) {
      try {
        conn.start();
      } catch (IOException e) {
        // Make sure we're in a reasonable state before propagating.
        log.error("Failed to start client", e);
        transitionToState(State.Closed);
        // Just in case the exception was somehow late in the handshake and we already started the
        // server command.
        serverCommand.stop();
        throw e;
      }

      var task = new HeartBeatTask(serverCommand, conn.getId());
      heartBeatHandle =
          periodTaskExecutor.scheduleAtFixedRate(
              task, HEARTBEAT_SECONDS, HEARTBEAT_SECONDS, TimeUnit.SECONDS);
    }
  }

  public void close() {
    if (transitionToState(State.Closed)) {
      if (heartBeatHandle != null) {
        heartBeatHandle.cancel(true);
      }

      serverCommand.stop();
      if (conn.isAlive()) {
        conn.close();
      }

      playerList.clear();
    }
  }

  public ServerCommand getServerCommand() {
    return serverCommand;
  }

  /**
   * @return who this client is currently speaking and acting as.
   */
  public ImpersonationState getImpersonation() {
    return impersonation;
  }

  /**
   * The map this client is currently showing, for code that needs the map but not the window.
   *
   * <p>For now this asks the window. Unlike {@code
   * MapTool.getFrame().getCurrentZoneRenderer().getZone()}, it does not fail where there is no
   * window -- on a server run without a UI, or in unit tests -- or when no map is open. It returns
   * {@code null} in all of those cases, so a caller can treat them all as "no map is open", which
   * most callers already handle.
   *
   * <p>Like the frame itself, this is meant to be called from the thread that runs macros and
   * updates the UI.
   *
   * @return the zone of the map this client is showing, or {@code null} if there is no window or no
   *     map is open.
   */
  public @Nullable Zone getCurrentZone() {
    var frame = MapTool.getFrame();
    if (frame == null) {
      return null;
    }
    var renderer = frame.getCurrentZoneRenderer();
    return renderer == null ? null : renderer.getZone();
  }

  public void setCurrentZone(@Nullable Zone zone) {
    var frame = MapTool.getFrame();
    if (frame == null) {
      // One day, when MapToolClient manages the current zone itself, there won't be a need for this
      // case.
      return;
    }

    if (zone == null) {
      frame.setCurrentZoneRenderer(null);
    } else {
      var renderer = frame.getZoneRenderer(zone.getId());
      frame.setCurrentZoneRenderer(renderer);
    }
  }

  public LocalPlayer getPlayer() {
    return player;
  }

  public List<Player> getPlayerList() {
    return Collections.unmodifiableList(playerList);
  }

  public void addPlayer(Player player) {
    if (!playerList.contains(player)) {
      playerList.add(player);
      new MapToolEventBus()
          .getMainEventBus()
          .post(new PlayerConnected(player, this.player.equals(player)));
      playerDatabase.playerSignedIn(player);

      playerList.sort((arg0, arg1) -> arg0.getName().compareToIgnoreCase(arg1.getName()));
    }
  }

  public void removePlayer(Player player) {
    playerList.remove(player);
    new MapToolEventBus().getMainEventBus().post(new PlayerDisconnected(player));
    playerDatabase.playerSignedOut(player);
  }

  public boolean isPlayerConnected(String playerName) {
    return playerList.stream().anyMatch(p -> p.getName().equalsIgnoreCase(playerName));
  }

  public PlayerDatabase getPlayerDatabase() {
    return playerDatabase;
  }

  public MapToolConnection getConnection() {
    return conn;
  }

  /**
   * @return A copy of the client's server policy.
   */
  public ServerPolicy getServerPolicy() {
    return new ServerPolicy(serverPolicy);
  }

  /**
   * Sets the client's server policy.
   *
   * <p>If this also needs to be updated remotely, call {@link
   * net.rptools.maptool.server.ServerCommand#setServerPolicy(net.rptools.maptool.server.ServerPolicy)}
   * as well.
   *
   * @param serverPolicy The new policy to set.
   */
  public void setServerPolicy(ServerPolicy serverPolicy) {
    this.serverPolicy = new ServerPolicy(serverPolicy);
  }

  public Campaign getCampaign() {
    return this.campaign;
  }

  public void setCampaign(Campaign campaign) {
    this.campaign = campaign;
  }

  private void onDisconnect(Connection connection) {
    /*
     * Three main cases:
     * 1. Expected disconnect. This will be part of a broader shutdown sequence and we don't need to
     *    do anything to clean up client or server state.
     * 2. Unexpected disconnect for remote server. Common case due to remote server shutdown or
     *    other lost connection. We need to clean up the connection, show an error to the user, and
     *    start a new personal server with a blank campaign.
     * 3. Unexpected disconnect for local server. A rare case where we lost connection without
     *    shutting down the server. We need to clean up the connection, stop the server, show an
     *    error to the user, and start a new personal server with the current campaign.
     */
    var disconnectExpected = currentState == State.Closed;

    if (!disconnectExpected) {
      // Keep any local server campaign around in the new personal server.
      final var newPersonalServerCampaign =
          localServer == null ? CampaignFactory.createBasicCampaign() : localServer.getCampaign();

      // Make sure the connection state is cleaned up since we can't count on it having been done.
      MapTool.disconnect();
      MapTool.stopServer();

      EventQueue.invokeLater(
          () -> {
            var errorText = I18N.getText("msg.error.server.disconnected");
            var connectionError = connection.getError();
            var errorMessage =
                errorText + (connectionError != null ? (": " + connectionError) : "");
            MapTool.showError(errorMessage);

            // hide map so player doesn't get a brief GM view
            MapTool.getFrame().setCurrentZoneRenderer(null);
            MapTool.getFrame().getToolbarPanel().getMapselect().setVisible(true);
            MapTool.getFrame().getAssetPanel().enableAssets();
            new CampaignManager().clearCampaignData();
            MapTool.getFrame().getToolbarPanel().setTokenSelectionGroupEnabled(true);

            try {
              MapTool.startPersonalServer(newPersonalServerCampaign);
            } catch (IOException | NoSuchAlgorithmException | InvalidKeySpecException e) {
              MapTool.showError(I18N.getText("msg.error.server.cantrestart"), e);
            }
          });
    }
  }

  private record HeartBeatTask(ServerCommand serverCommand, String name) implements Runnable {
    @Override
    public void run() {
      log.debug("HeartBeatTask(…, {})#run()", name);
      serverCommand.heartbeat(name);
    }
  }
}
