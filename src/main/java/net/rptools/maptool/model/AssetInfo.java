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
package net.rptools.maptool.model;

import java.util.Properties;
import javax.annotation.Nullable;
import net.rptools.lib.MD5Key;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.tika.mime.MediaType;

/**
 * Metadata for an asset.
 *
 * <p>This includes all possible fields from a cached asset's `.info` file. Since most fields have
 * at one point or another not existed, most are nullable.
 *
 * @param name The name of the asset. While this is almost always going to be present, it isn't
 *     guaranteed and should not be relied on.
 * @param type The type of the asset. This may not be present, in which case it cannot be assumed.
 * @param mediaType The media type of the asset. This relates to {@link #type()} but may not be as
 *     specific.
 * @param hashAlgorithm How the asset is hashed into an MD5Key. If not present, defaults to {@code
 *     "MD5"}.
 * @param version The version of the asset cache. If not present, defaults to 0.
 */
public record AssetInfo(
    @Nullable String name,
    @Nullable Asset.Type type,
    @Nullable MediaType mediaType,
    String hashAlgorithm,
    int version) {

  private static final Logger log = LogManager.getLogger(AssetInfo.class);

  public static AssetInfo parse(MD5Key id, Properties props) {
    String name = props.getProperty(AssetManager.NAME);
    if (name == null || name.isBlank()) {
      name = null;
    }

    Asset.Type type = null;
    {
      var typeStr = props.getProperty(AssetManager.TYPE);
      if (typeStr != null && !typeStr.isBlank()) {
        try {
          type = Asset.Type.valueOf(typeStr);
        } catch (IllegalArgumentException e) {
          log.warn("Unknown type '{}' for asset {}", typeStr, id, e);
        }
      }
    }

    MediaType mediaType = null;
    {
      var mediaTypeStr = props.getProperty(AssetManager.MEDIA_TYPE);
      if (mediaTypeStr != null && !mediaTypeStr.isBlank()) {
        mediaType = MediaType.parse(mediaTypeStr);
        if (mediaType == null) {
          log.warn("Unable to parse mediaType '{}' for asset {}", mediaTypeStr, id);
        }
      }
    }

    var hashAlgorithm =
        props.getProperty(AssetManager.HASH_ALGORITHM, AssetManager.DEFAULT_HASH_ALGORITHM);

    int version = 0;
    {
      var versionStr = props.getProperty(AssetManager.VERSION);
      if (versionStr != null && !versionStr.isBlank()) {
        try {
          version = Integer.parseInt(versionStr);
        } catch (NumberFormatException e) {
          log.warn("Unable to parse version '{}' for asset {}", versionStr, id);
        }
      }
    }

    return new AssetInfo(name, type, mediaType, hashAlgorithm, version);
  }
}
