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
import net.rptools.lib.MD5Key;
import net.rptools.maptool.model.Asset;
import net.rptools.maptool.model.AssetManager;
import net.rptools.maptool.transfer.ConsumerListener;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Handles incoming segmented assets
 *
 * @author trevor
 */
public class AssetTransferHandler implements ConsumerListener {
  private static final Logger log = LogManager.getLogger(AssetTransferHandler.class);

  @Override
  public void assetComplete(MD5Key id, String name, byte[] assetData) {
    Asset asset;
    try {
      asset = Asset.createAssetDetectType(name, assetData);
    } catch (IOException ioe) {
      log.error("Error loading composed asset file: {}", id, ioe);
      return;
    }

    if (!asset.getMD5Key().equals(id)) {
      log.warn("Received an invalid image: expected {} but got {}", id, asset.getMD5Key());
      return;
    }

    // Install it into our system
    AssetManager.putAsset(asset);
    MapTool.getFrame().refresh();
  }

  @Override
  public void assetFailed(MD5Key id) {
    Asset asset = Asset.createBrokenImageAsset(id);
    // Install it into our system
    AssetManager.putAsset(asset);
    MapTool.getFrame().refresh();
  }

  @Override
  public void assetUpdated(MD5Key id) {
    // Nothing to do
  }

  @Override
  public void assetAdded(MD5Key id) {
    // Nothing to do
  }
}
