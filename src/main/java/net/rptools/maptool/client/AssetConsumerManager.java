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

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import net.rptools.lib.MD5Key;
import net.rptools.maptool.server.proto.AssetChunkDto;
import net.rptools.maptool.transfer.AssetConsumer;
import net.rptools.maptool.transfer.ConsumerListener;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

public class AssetConsumerManager {
  private static final Logger log = LogManager.getLogger(AssetConsumerManager.class);
  private final Map<MD5Key, AssetConsumer> consumerMap = new HashMap<>();
  private final List<ConsumerListener> consumerListenerList = new CopyOnWriteArrayList<>();

  public AssetConsumerManager() {}

  /** Clear out all existing consumers and producers */
  public synchronized void flush() {
    consumerMap.clear();
  }

  /**
   * Add the corresponding consumer that is expecting to receive chunks. Add a ConsumerListener to
   * know when the asset is complete
   *
   * @param consumer the consumer which will receive the chunks
   */
  public synchronized void addConsumer(AssetConsumer consumer) {
    if (consumerMap.get(consumer.getId()) != null) {
      throw new IllegalArgumentException("Asset is already being downloaded: " + consumer.getId());
    }
    consumerMap.put(consumer.getId(), consumer);
    for (ConsumerListener listener : consumerListenerList) {
      listener.assetAdded(consumer.getId());
    }
  }

  /**
   * Update the appropriate asset. To be notified when the asset is complete add a ConsumerListener.
   * When the asset is complete it will be removed from the internal map automatically
   *
   * @param chunk the chunk to with the data of the update
   */
  public synchronized void update(AssetChunkDto chunk) {
    AssetConsumer consumer = consumerMap.get(new MD5Key(chunk.getId()));
    if (consumer == null) {
      log.warn("Attempted to update an unrecognized AssetConsumer for asset {}", chunk.getId());
      // No harm, no foul.
      return;
    }

    switch (chunk.getTypeCase()) {
      case UPDATE -> updateTransfer(consumer, chunk.getUpdate().asReadOnlyByteBuffer());
      case COMPLETE -> completeTransfer(consumer);
      case FAIL -> failTransfer(consumer);
      case TYPE_NOT_SET -> log.warn("Received invalid chunk for asset {}", chunk.getId());
    }
  }

  private void updateTransfer(AssetConsumer consumer, ByteBuffer data) {
    try {
      consumer.update(data);
    } catch (IOException e) {
      log.error("Failed to incorporate chunk for asset {}", consumer.getId(), e);
      // The consumer will be missing data, or the provided data doesn't make sense. So this
      // asset cannot be rescued.
      failTransfer(consumer);
      return;
    }

    for (ConsumerListener listener : consumerListenerList) {
      listener.assetUpdated(consumer.getId());
    }
  }

  private void completeTransfer(AssetConsumer consumer) {
    var got = consumer.getCurrentSize();
    var expected = consumer.getSize();
    if (got < expected) {
      log.warn(
          "Received less data than expected for asset {}: got {} but expected {}",
          consumer.getId(),
          consumer.getCurrentSize(),
          consumer.getSize());
      failTransfer(consumer);
      return;
    }

    consumerMap.remove(consumer.getId());
    for (ConsumerListener listener : consumerListenerList) {
      listener.assetComplete(consumer.getId(), consumer.getName(), consumer.getData());
    }
  }

  private void failTransfer(AssetConsumer consumer) {
    consumerMap.remove(consumer.getId());
    for (ConsumerListener listener : consumerListenerList) {
      listener.assetFailed(consumer.getId());
    }
  }

  /**
   * Get a list of current asset consumers, this is a good way to know what's going on in the system
   *
   * @return a list of consumers for the asset
   */
  public synchronized List<AssetConsumer> getAssetConsumers() {
    return new ArrayList<>(consumerMap.values());
  }

  public void addConsumerListener(ConsumerListener listener) {
    consumerListenerList.add(listener);
  }

  public void removeConsumerListener(ConsumerListener listener) {
    consumerListenerList.remove(listener);
  }
}
