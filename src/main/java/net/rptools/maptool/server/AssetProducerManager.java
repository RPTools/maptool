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

import java.io.IOException;
import java.util.LinkedList;
import java.util.List;
import net.rptools.maptool.server.proto.AssetChunkDto;
import net.rptools.maptool.transfer.AssetProducer;

public class AssetProducerManager {
  private final List<AssetProducer> producerList = new LinkedList<>();

  /**
   * Add a new producer to the chunk queue. Assumes that the header has already been transferred to
   * the consumer. Producer chunks can then be retrieved via nextChunk()
   *
   * @param producer the new producer
   */
  public synchronized void addProducer(AssetProducer producer) {
    producerList.add(producer);
  }

  /**
   * Get the next chunk from the available producers
   *
   * @param size size of the data to retrieve
   * @throws IOException if an I/O error occurs or current position in the file is wrong
   * @return an {@link AssetChunkDto} with the next size bytes of data
   */
  public synchronized AssetChunkDto nextChunk(int size) throws IOException {
    if (producerList.size() == 0) {
      return null;
    }
    AssetProducer producer = producerList.remove(0);
    AssetChunkDto chunk = producer.nextChunk(size);
    if (!producer.isComplete()) {
      producerList.add(producer);
    }
    return chunk;
  }
}
