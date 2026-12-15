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
package net.rptools.maptool.model.gamedata;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import net.rptools.maptool.model.gamedata.data.DataValueFactory;
import net.rptools.maptool.model.gamedata.proto.GameDataDto;
import net.rptools.maptool.model.gamedata.proto.GameDataValueDto;
import net.rptools.maptool.model.library.addon.AddOnTestLibrary;
import org.junit.jupiter.api.Test;

/** What the store that tells the server about changes sends. */
class DataStoreUpdateClientsProxyTest {
  private final DataStoreUpdateClientsProxy proxy =
      new DataStoreUpdateClientsProxy(new MemoryDataStore());

  @Test
  void aNamespaceIsSentWhenItIsCreatedAndNotAgain() {
    try (var mocks = AddOnTestLibrary.mockMapTool(true)) {
      proxy.ensureNamespace("addon:", "net.example");
      proxy.ensureNamespace("addon:", "net.example");

      verify(mocks.serverCommand(), times(1)).updateDataNamespace(any());
    }
  }

  @Test
  void aValueSetOnANamespaceFromEnsureNamespaceIsSent() {
    try (var mocks = AddOnTestLibrary.mockMapTool(true)) {
      proxy
          .ensureNamespace("addon:", "net.example")
          .setProperty(DataValueFactory.fromString("a", "1"));
      proxy
          .ensureNamespace("addon:", "net.example")
          .setProperty(DataValueFactory.fromString("b", "2"));

      verify(mocks.serverCommand())
          .updateData(eq("addon:"), eq("net.example"), argThat(v -> v.getName().equals("a")));
      verify(mocks.serverCommand())
          .updateData(eq("addon:"), eq("net.example"), argThat(v -> v.getName().equals("b")));
    }
  }

  @Test
  void importingThroughItSendsTheNamespaceAndEveryValue() {
    try (var mocks = AddOnTestLibrary.mockMapTool(true)) {
      new GameDataImporter(proxy)
          .importData(
              GameDataDto.newBuilder()
                  .setType("campaign")
                  .setNamespace("notes")
                  .addValues(GameDataValueDto.newBuilder().setName("a").setStringValue("x"))
                  .addValues(GameDataValueDto.newBuilder().setName("b").setStringValue("y"))
                  .build());

      verify(mocks.serverCommand(), times(1)).updateDataNamespace(any());
      verify(mocks.serverCommand(), times(2)).updateData(eq("campaign"), eq("notes"), any());
      verify(mocks.serverCommand(), never()).removeData(any(), any(), any());
    }
  }
}
