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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import net.rptools.maptool.model.gamedata.proto.DataStoreDto;
import net.rptools.maptool.model.gamedata.proto.GameDataDto;
import net.rptools.maptool.model.gamedata.proto.GameDataValueDto;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/** The server's compressed copy of the game data. */
class ServerGameDataTest {
  private final ServerGameData data = new ServerGameData();

  private static GameDataDto namespace(String ns, GameDataValueDto... values) {
    return GameDataDto.newBuilder()
        .setType("addon")
        .setNamespace(ns)
        .addAllValues(List.of(values))
        .build();
  }

  private static GameDataValueDto string(String name, String value) {
    return GameDataValueDto.newBuilder().setName(name).setStringValue(value).build();
  }

  @Test
  void whatGoesInComesBackOut() {
    var value =
        GameDataValueDto.newBuilder().setName("list").setJsonValue("[1,\"two\",{\"3\":4}]").build();
    data.add(namespace("net.example", value));

    var store = data.toDto();
    assertEquals("default", store.getDataStoreType());
    assertEquals(1, store.getDataCount());
    assertEquals("addon", store.getData(0).getType());
    assertEquals("net.example", store.getData(0).getNamespace());
    assertEquals(List.of(value), store.getData(0).getValuesList());
  }

  @Test
  @Timeout(5)
  void anAssetValueIsKeptAsItsIdWithoutWaitingForTheAsset() {
    // No such asset exists anywhere; a client importing this would wait for it.
    var value =
        GameDataValueDto.newBuilder()
            .setName("portrait")
            .setAssetValue("0123456789abcdef0123456789abcdef")
            .build();
    data.add(namespace("net.example", value));

    assertEquals(List.of(value), data.toDto().getData(0).getValuesList());
  }

  @Test
  void largeValuesAreHeldCompressed() {
    var json = new StringBuilder("[");
    for (int i = 0; i < 20_000; i++) {
      json.append("{\"name\":\"Creature ").append(i).append("\",\"level\":").append(i % 25);
      json.append(",\"traits\":[\"common\",\"humanoid\"]},");
    }
    json.append("{}]");
    var value = GameDataValueDto.newBuilder().setName("npcs").setJsonValue(json.toString()).build();
    data.add(namespace("net.example", value));

    long raw = value.getSerializedSize();
    assertTrue(
        data.compressedSize() * 5 < raw,
        "compressed " + data.compressedSize() + " bytes of " + raw);
    assertEquals(List.of(value), data.toDto().getData(0).getValuesList());
  }

  @Test
  void aValueForANamespaceThatDoesNotExistCreatesIt() {
    data.set("addon", "net.example.new", string("a", "b"));

    assertEquals(1, data.toDto().getDataCount());
    assertEquals("net.example.new", data.toDto().getData(0).getNamespace());
    assertEquals(List.of(string("a", "b")), data.toDto().getData(0).getValuesList());
  }

  @Test
  void replaceDropsWhatWasHeldBefore() {
    data.add(namespace("net.example.old", string("a", "b")));

    data.replace(
        DataStoreDto.newBuilder().addData(namespace("net.example.new", string("c", "d"))).build());

    var store = data.toDto();
    assertEquals(1, store.getDataCount());
    assertEquals("net.example.new", store.getData(0).getNamespace());
  }
}
