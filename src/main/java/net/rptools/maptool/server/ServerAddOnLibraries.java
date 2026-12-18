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

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import net.rptools.maptool.model.library.proto.AddOnLibraryDto;
import net.rptools.maptool.model.library.proto.AddOnLibraryListDto;
import net.rptools.maptool.model.library.proto.AddOnLibraryListDto.AddOnLibraryEntryDto;
import net.rptools.maptool.server.proto.TransferableAddOnLibraryDto;

/**
 * The server's own list of the campaign's add-on libraries, which it sends to each player who
 * joins.
 *
 * <p>The libraries are stored, not registered: the server never runs them. A joining player needs
 * only each library's namespace and the asset key of its file, to fetch the file and register the
 * library itself. Libraries added while the server runs are held with those and their version,
 * which is all an add message carries; the ones the server starts with keep the host's details.
 * Namespaces are compared without case, as clients register them.
 *
 * <p>All methods are thread safe.
 */
public final class ServerAddOnLibraries {

  /** Lower-case namespace to the library's entry. */
  private final Map<String, AddOnLibraryEntryDto> libraries = new LinkedHashMap<>();

  /**
   * Replaces everything held with the given list.
   *
   * @param list the libraries to hold.
   */
  public synchronized void replace(AddOnLibraryListDto list) {
    libraries.clear();
    for (var entry : list.getLibrariesList()) {
      libraries.put(key(entry.getDetails().getNamespace()), entry);
    }
  }

  /**
   * Adds libraries as a client applies an {@code ADD_ADD_ON_LIBRARY_MSG}: a library replaces the
   * one with the same namespace.
   *
   * @param addOns the libraries added.
   */
  public synchronized void add(Collection<TransferableAddOnLibraryDto> addOns) {
    for (var addOn : addOns) {
      var details =
          AddOnLibraryDto.newBuilder()
              .setNamespace(addOn.getNamespace())
              .setVersion(addOn.getVersion());
      var entry =
          AddOnLibraryEntryDto.newBuilder().setDetails(details).setMd5Hash(addOn.getAssetKey());
      libraries.put(key(addOn.getNamespace()), entry.build());
    }
  }

  /**
   * Removes the libraries with the given namespaces, as a client applies a {@code
   * REMOVE_ADD_ON_LIBRARY_MSG}.
   *
   * @param namespaces the namespaces of the libraries removed.
   */
  public synchronized void remove(Collection<String> namespaces) {
    for (var namespace : namespaces) {
      libraries.remove(key(namespace));
    }
  }

  /** Removes all the libraries, as a client applies a {@code REMOVE_ALL_ADD_ON_LIBRARIES_MSG}. */
  public synchronized void clear() {
    libraries.clear();
  }

  /**
   * Returns the libraries held, as sent to a joining player.
   *
   * @return the libraries held.
   */
  public synchronized AddOnLibraryListDto toDto() {
    return AddOnLibraryListDto.newBuilder().addAllLibraries(libraries.values()).build();
  }

  private static String key(String namespace) {
    return namespace.toLowerCase(Locale.ROOT);
  }
}
