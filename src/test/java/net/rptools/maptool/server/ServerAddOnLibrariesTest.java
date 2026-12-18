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

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import net.rptools.maptool.model.library.proto.AddOnLibraryDto;
import net.rptools.maptool.model.library.proto.AddOnLibraryListDto;
import net.rptools.maptool.model.library.proto.AddOnLibraryListDto.AddOnLibraryEntryDto;
import net.rptools.maptool.server.proto.TransferableAddOnLibraryDto;
import org.junit.jupiter.api.Test;

class ServerAddOnLibrariesTest {

  private static TransferableAddOnLibraryDto addOn(String namespace, String version, String key) {
    return TransferableAddOnLibraryDto.newBuilder()
        .setNamespace(namespace)
        .setVersion(version)
        .setAssetKey(key)
        .build();
  }

  /** Each library as "namespace version md5", in the order held. */
  private static List<String> held(ServerAddOnLibraries libraries) {
    return libraries.toDto().getLibrariesList().stream()
        .map(
            e ->
                e.getDetails().getNamespace()
                    + " "
                    + e.getDetails().getVersion()
                    + " "
                    + e.getMd5Hash())
        .toList();
  }

  @Test
  void addedLibrariesAreSentWithTheirNamespaceVersionAndAssetKey() {
    var libraries = new ServerAddOnLibraries();

    libraries.add(
        List.of(addOn("net.example.one", "1.0", "key1"), addOn("net.example.two", "2.0", "key2")));

    assertEquals(List.of("net.example.one 1.0 key1", "net.example.two 2.0 key2"), held(libraries));
  }

  @Test
  void aLibraryReplacesTheOneWithTheSameNamespaceWhateverItsCase() {
    var libraries = new ServerAddOnLibraries();
    libraries.add(List.of(addOn("net.example.One", "1.0", "key1")));

    libraries.add(List.of(addOn("net.example.one", "1.1", "key2")));

    assertEquals(List.of("net.example.one 1.1 key2"), held(libraries));
  }

  @Test
  void removingIgnoresCaseAndUnknownNamespaces() {
    var libraries = new ServerAddOnLibraries();
    libraries.add(
        List.of(addOn("net.example.one", "1.0", "key1"), addOn("net.example.two", "2.0", "key2")));

    libraries.remove(List.of("NET.EXAMPLE.ONE", "net.example.missing"));

    assertEquals(List.of("net.example.two 2.0 key2"), held(libraries));
  }

  @Test
  void clearRemovesEverything() {
    var libraries = new ServerAddOnLibraries();
    libraries.add(List.of(addOn("net.example.one", "1.0", "key1")));

    libraries.clear();

    assertEquals(List.of(), held(libraries));
  }

  @Test
  void replaceKeepsTheEntriesItIsGiven() {
    var libraries = new ServerAddOnLibraries();
    libraries.add(List.of(addOn("net.example.old", "1.0", "key0")));
    var entry =
        AddOnLibraryEntryDto.newBuilder()
            .setDetails(
                AddOnLibraryDto.newBuilder()
                    .setNamespace("net.example.host")
                    .setVersion("3.0")
                    .setName("Host's add-on"))
            .setMd5Hash("key3")
            .build();

    libraries.replace(AddOnLibraryListDto.newBuilder().addLibraries(entry).build());

    assertEquals(List.of(entry), libraries.toDto().getLibrariesList());
  }
}
