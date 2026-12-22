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

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import net.rptools.clientserver.simple.connection.Connection;
import net.rptools.maptool.common.MapToolConstants;
import net.rptools.maptool.server.proto.AssetChunkDto;
import net.rptools.maptool.server.proto.Message;
import net.rptools.maptool.server.proto.UpdateAssetTransferMsg;
import net.rptools.maptool.transfer.AssetProducer;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

public class AssetProducerManager implements AutoCloseable {
  private static final Logger log = LogManager.getLogger(AssetProducerManager.class);

  /** The connection on which we'll send asset transfer messages. */
  private final Connection connection;

  /**
   * All current asset producers.
   *
   * <p>This list is populated by {@link #addProducer(AssetProducer)} and cleared in {@link #sender}
   * as they complete (or after this manager is closed).
   */
  private final List<AssetProducer> producerList = new CopyOnWriteArrayList<>();

  private final AtomicBoolean closed = new AtomicBoolean(false);
  private final Thread sender;

  public AssetProducerManager(Connection connection) {
    this.connection = connection;

    this.sender =
        Thread.ofVirtual()
            .name(String.format("AssetProducerManager[%s]-sender", connection.getId()))
            .start(this::sender);
  }

  /**
   * Stops the asset production thread and discards any installed {@link AssetProducer}.
   *
   * @implNote This is {@code synchronized} so that {@link #addProducer(AssetProducer)} can check
   *     the flag before inserting new producers. The {@link #closed} flag still needs to be atomic
   *     so that the {@link #sender} thread can check it.
   */
  public void close() {
    synchronized (this) {
      if (this.closed.compareAndSet(false, true)) {
        sender.interrupt();
      }
    }
    // The connection is going away, so at least try to wait for the sender thread to stop so it
    // doesn't send chunks on a stale connection. This shouldn't take very long, but just in case
    // we'll set a time limit. It's not the end of the world if the thread continues on, but it
    // could cause some error spam.
    try {
      sender.join(10);
    } catch (InterruptedException e) {
      log.warn("Interrupted while closing the sender thread", e);
    }
  }

  /**
   * Add a new producer to the chunk queue. Assumes that the header has already been transferred to
   * the consumer. Producer chunks can then be retrieved via nextChunk()
   *
   * @implNote This is {@code synchronized} so that an ill-timed {@link #close()} call does not
   *     render our check invalid.
   * @param producer the new producer
   */
  public void addProducer(AssetProducer producer) {
    synchronized (this) {
      if (!this.closed.get()) {
        // Were we not synchronized, then here we could already find we were closed despite just
        // checking it!
        producerList.add(producer);
      }
    }
  }

  private void sender() {
    while (!closed.get()) {
      boolean sentAChunk = false;

      for (var producer : producerList) {
        // In case we get asked to stop partway through, we check before each producer.
        if (closed.get()) {
          return;
        }

        AssetChunkDto chunk = producer.nextChunk();
        if (chunk.hasComplete()) {
          // Whether an error or successfully completed transfer, don't keep the producer queued.
          producerList.remove(producer);
        }

        sentAChunk = true;
        // Whether a data chunk, an error, or a completion, they all get sent the same way.
        var msg = UpdateAssetTransferMsg.newBuilder().setChunk(chunk);
        connection.sendMessage(
            MapToolConstants.Channel.IMAGE,
            Message.newBuilder().setUpdateAssetTransferMsg(msg).build().toByteArray());
      }

      if (!sentAChunk) {
        // Didn't accomplish anything, so take break to let some data come in.
        try {
          Thread.sleep(500);
        } catch (InterruptedException e) {
          // Don't worry about. We may have been asked to stop, but that will get checked in the
          // next iteration.
        }
      }
    }

    // For our final act, remove any active producers.
    // For now, not much to do. But in the future, if producers need to be closed or something, this
    // would be the place to do it.
    // This is synchronized to make sure we don't run afoul of the closed check in
    // `#addProducer(AssetProducer)`.
    synchronized (this) {
      producerList.clear();
    }
  }
}
