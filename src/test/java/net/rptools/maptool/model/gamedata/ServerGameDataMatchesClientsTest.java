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

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Set;
import java.util.TreeSet;
import net.rptools.maptool.model.gamedata.proto.DataStoreDto;
import net.rptools.maptool.model.gamedata.proto.GameDataDto;
import net.rptools.maptool.model.gamedata.proto.GameDataValueDto;
import net.rptools.maptool.server.ServerGameData;
import org.junit.jupiter.api.Test;

/**
 * The server's copy of the game data ends up the same as a client's store after the same updates,
 * applied the way a client applies them.
 */
class ServerGameDataMatchesClientsTest {
  private final MemoryDataStore client = new MemoryDataStore();
  private final GameDataImporter importer = new GameDataImporter(client);
  private final ServerGameData server = new ServerGameData();

  private static GameDataValueDto string(String name, String value) {
    return GameDataValueDto.newBuilder().setName(name).setStringValue(value).build();
  }

  private static GameDataValueDto json(String name, String value) {
    return GameDataValueDto.newBuilder().setName(name).setJsonValue(value).build();
  }

  private static GameDataDto namespace(String type, String ns, GameDataValueDto... values) {
    return GameDataDto.newBuilder()
        .setType(type)
        .setNamespace(ns)
        .addAllValues(Set.of(values))
        .build();
  }

  /** Every namespace, and every value as text, of a client's store. */
  private Set<String> contents(MemoryDataStore store) {
    var out = new TreeSet<String>();
    for (var type : store.getPropertyTypes()) {
      for (var ns : store.getPropertyNamespaces(type)) {
        out.add(type + "/" + ns);
        for (var value : store.getNamespace(type, ns).orElseThrow().toDto().getValuesList()) {
          out.add(type + "/" + ns + ": " + value.toString().replace('\n', ' '));
        }
      }
    }
    return out;
  }

  /** Every namespace, and every value as text, of the server's copy. */
  private static Set<String> contents(DataStoreDto store) {
    var out = new TreeSet<String>();
    for (var ns : store.getDataList()) {
      out.add(ns.getType() + "/" + ns.getNamespace());
      for (var value : ns.getValuesList()) {
        out.add(
            ns.getType() + "/" + ns.getNamespace() + ": " + value.toString().replace('\n', ' '));
      }
    }
    return out;
  }

  @Test
  void theSameUpdatesLeaveTheSameData() throws Exception {
    var store =
        DataStoreDto.newBuilder()
            .addData(
                namespace(
                    "addon",
                    "net.example.one",
                    string("title", "One"),
                    json("list", "[1,2,3]"),
                    GameDataValueDto.newBuilder().setName("count").setLongValue(3).build(),
                    GameDataValueDto.newBuilder().setName("ratio").setDoubleValue(0.5).build(),
                    GameDataValueDto.newBuilder().setName("on").setBooleanValue(true).build(),
                    GameDataValueDto.newBuilder()
                        .setName("later")
                        .setUndefinedStringValue(true)
                        .build()))
            .addData(namespace("addon", "net.example.empty"))
            .build();
    importer.importData(store);
    server.add(store);

    // A second namespace update adds to the first and replaces a value of the same name.
    var more =
        namespace("addon", "net.example.one", json("map", "{\"a\":1}"), string("title", "Uno"));
    importer.importData(more);
    server.add(more);

    // Single values: one replaced, one set where it was undefined, one new.
    for (var value :
        new GameDataValueDto[] {
          string("title", "Ein"), string("later", "now"), json("other", "{\"b\":[true,null]}")
        }) {
      importer.importData(client.ensureNamespace("addon", "net.example.one"), value);
      server.set("addon", "net.example.one", value);
    }

    client.getNamespace("addon", "net.example.one").orElseThrow().removeProperty("ratio");
    server.remove("addon", "net.example.one", "ratio");

    // A single value for a namespace that doesn't exist yet creates it, as a client applies an
    // UPDATE_DATA_MSG.
    importer.importData(client.ensureNamespace("campaign", "notes"), string("a", "x"));
    server.set("campaign", "notes", string("a", "x"));

    assertEquals(contents(client), contents(server.toDto()));
  }

  @Test
  void clearingRemovesEverything() throws Exception {
    var store =
        DataStoreDto.newBuilder().addData(namespace("addon", "x", string("a", "b"))).build();
    importer.importData(store);
    server.add(store);

    client.clear();
    server.clear();

    assertEquals(Set.of(), contents(client));
    assertEquals(contents(client), contents(server.toDto()));
  }
}
