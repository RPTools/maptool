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
package net.rptools.maptool.transfer;

import static org.junit.jupiter.api.Assertions.*;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import net.rptools.lib.MD5Key;
import net.rptools.maptool.server.proto.AssetChunkDto;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class AssetTransferTest {

  @Test
  @DisplayName("Test Basic Transfer.")
  void testBasicTransfer() throws Exception {

    byte[] data = new byte[1024];
    for (int i = 0; i < 1024; i++) {
      data[i] = (byte) i;
    }

    File tmpFile = createTempFile(data);

    // PRODUCER
    AssetProducer producer = new AssetProducer(new MD5Key("Testing"), "onetwo", tmpFile, 10);
    AssetHeader header = producer.getHeader();

    assertNotNull(header);
    assertEquals(data.length, header.size());

    // CONSUMER
    AssetConsumer consumer = new AssetConsumer(header);

    // TEST
    var completed = false;
    while (!completed) {
      AssetChunkDto chunk = producer.nextChunk();

      if (chunk.hasUpdate()) {
        consumer.update(chunk.getUpdate().asReadOnlyByteBuffer());
      } else {
        completed = true;
      }
    }

    // CHECK
    var consumerData = consumer.getData();
    assertEquals(data.length, consumerData.length);

    assertArrayEquals(data, consumerData, "The consumer should have the same data as the original");

    // CLEANUP
    tmpFile.delete();
  }

  File createTempFile(byte[] data) throws IOException {

    File file = new File("tmp.dat");
    FileOutputStream out = new FileOutputStream(file);

    out.write(data);

    out.close();

    return file;
  }
}
