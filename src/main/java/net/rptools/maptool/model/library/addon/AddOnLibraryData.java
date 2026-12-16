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
package net.rptools.maptool.model.library.addon;

import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;
import net.rptools.maptool.model.gamedata.Namespace;
import net.rptools.maptool.model.gamedata.data.DataValue;
import net.rptools.maptool.model.gamedata.data.DataValueFactory;
import net.rptools.maptool.model.library.data.LibraryData;

/** Class to access the data for an AddOnLibrary. */
public class AddOnLibraryData implements LibraryData {
  /** If the library needs initialization. */
  private static final String NEEDS_INIT_KEY = "internal:needsInit";

  /** The AddOnLibrary this data is for. */
  private final AddOnLibrary addOnLibrary;

  private final Namespace dataNameSpace;

  /**
   * Creates a new AddOnLibraryData.
   *
   * @param addOnLibrary The AddOnLibrary the data is for.
   * @param dataNameSpace The namespace for the data.
   */
  AddOnLibraryData(AddOnLibrary addOnLibrary, Namespace dataNameSpace) {
    this.addOnLibrary = addOnLibrary;
    this.dataNameSpace = dataNameSpace;
  }

  @Override
  public CompletableFuture<Set<String>> getAllKeys() {
    return CompletableFuture.completedFuture(
        dataNameSpace.getProperties().stream().map(DataValue::getName).collect(Collectors.toSet()));
  }

  @Override
  public CompletableFuture<DataValue> getValue(String key) {
    return CompletableFuture.completedFuture(dataNameSpace.getProperty(key));
  }

  @Override
  public CompletableFuture<Void> setData(DataValue value) {
    dataNameSpace.setProperty(value);
    return CompletableFuture.completedFuture(null);
  }

  @Override
  public CompletableFuture<DataValue> getStaticData(String path) {
    return addOnLibrary.readFile(path);
  }

  @Override
  public CompletableFuture<DataValue> getPublicStaticData(String path) {
    if (!path.replaceFirst("^/", "").startsWith("public/")) {
      return CompletableFuture.completedFuture(DataValueFactory.undefined(path));
    }

    return addOnLibrary
        .allowsUriAccess()
        .thenCompose(
            allow -> {
              if (!allow) {
                return CompletableFuture.completedFuture(DataValueFactory.undefined(path));
              } else {
                return getStaticData(path);
              }
            });
  }

  /**
   * Initializes the data for this library, only needs to be called once but safe to call multiple
   * times.
   *
   * @return A future that completes when the data is initialized.
   */
  CompletableFuture<Void> initialize() {
    dataNameSpace.setPropertyIfNotSet(DataValueFactory.fromBoolean(NEEDS_INIT_KEY, true));
    return CompletableFuture.completedFuture(null);
  }

  CompletableFuture<Boolean> needsInitialization() {
    return CompletableFuture.completedFuture(dataNameSpace.getProperty(NEEDS_INIT_KEY).asBoolean());
  }

  public CompletableFuture<Void> setNeedsToBeInitialized(boolean needsToBeInitialized) {
    dataNameSpace.setProperty(DataValueFactory.fromBoolean(NEEDS_INIT_KEY, needsToBeInitialized));
    return CompletableFuture.completedFuture(null);
  }
}
