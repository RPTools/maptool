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

import com.google.protobuf.ByteString;
import com.google.protobuf.Empty;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import net.rptools.lib.MD5Key;
import net.rptools.maptool.server.proto.AssetChunkDto;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Creates data chunks for transferring binary data. Assumes large datasets (otherwise it would be a
 * direct transfer) so expects the data to be streamed from a file
 *
 * @author trevor
 */
public class AssetProducer {
  private static final Logger log = LogManager.getLogger(AssetProducer.class);
  private MD5Key id;
  private String name;
  private File assetFile;
  private final byte[] buffer;
  private long length;
  private long currentPosition = 0;

  public AssetProducer(MD5Key id, String name, File assetFile, int chunkSize) {
    if (assetFile == null || !assetFile.exists() || assetFile.isDirectory()) {
      throw new IllegalArgumentException(assetFile + " is an invalid asset path");
    }
    this.id = id;
    this.name = name;
    this.assetFile = assetFile;
    this.buffer = new byte[chunkSize];
    this.length = assetFile.length();
  }

  /**
   * @return the header needed to create the corresponding AssetConsumer
   */
  public AssetHeader getHeader() {
    return new AssetHeader(id, name, assetFile.length());
  }

  /**
   * Get the next chunk of data
   *
   * @return an {@link AssetChunkDto} with the next chunk of data
   */
  public AssetChunkDto nextChunk() {
    var size = buffer.length;
    if (currentPosition + size > length) {
      size = (int) (length - currentPosition);
    }
    if (size <= 0) {
      return AssetChunkDto.newBuilder()
          .setId(id.toString())
          .setComplete(Empty.newBuilder())
          .build();
    }

    int bytesRead;
    try (FileInputStream in = new FileInputStream(assetFile)) {
      var bytesSkipped = in.skip(currentPosition);
      if (bytesSkipped < currentPosition) {
        throw new IOException("Could not seek to the correct file position");
      }

      bytesRead = in.read(buffer, 0, size);
    } catch (IOException e) {
      log.error("Error while reading chunk for asset {}", id, e);
      return AssetChunkDto.newBuilder().setId(id.toString()).setFail(Empty.newBuilder()).build();
    }
    if (bytesRead < 0) {
      // EOF
      return AssetChunkDto.newBuilder()
          .setId(id.toString())
          .setComplete(Empty.newBuilder())
          .build();
    }

    currentPosition += bytesRead;

    return AssetChunkDto.newBuilder()
        .setId(id.toString())
        .setUpdate(ByteString.copyFrom(buffer, 0, bytesRead))
        .build();
  }
}
