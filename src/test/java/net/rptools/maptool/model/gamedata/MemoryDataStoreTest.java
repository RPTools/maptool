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

import static org.junit.jupiter.api.Assertions.*;

import java.util.concurrent.ExecutionException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class MemoryDataStoreTest {

  private MemoryDataStore mds1;
  private MemoryDataStore mds2;

  private MemoryDataStore emptyMds;

  @BeforeEach
  void setUp() {
    mds1 = new MemoryDataStore();
    mds1.ensureNamespace("testType", "testNamespace");

    mds2 = new MemoryDataStore();
    mds2.ensureNamespace("testType2", "testNamespace");
    mds2.ensureNamespace("testType2", "testNamespace2");
    mds2.ensureNamespace("testType3", "testNamespace3");

    emptyMds = new MemoryDataStore();
  }

  @Test
  void getPropertyTypes() {
    assertAll(
        () -> assertEquals(1, mds1.getPropertyTypes().size()),
        () -> assertEquals(2, mds2.getPropertyTypes().size()),
        () -> assertEquals(0, emptyMds.getPropertyTypes().size()),
        () -> assertTrue(mds1.getPropertyTypes().contains("testType")),
        () -> assertTrue(mds2.getPropertyTypes().contains("testType2")),
        () -> assertTrue(mds2.getPropertyTypes().contains("testType3")));
  }

  @Test
  void getPropertyNamespaces() throws Exception {
    assertAll(
        () -> assertEquals(1, mds1.getPropertyNamespaces("testType").size()),
        () -> assertEquals(2, mds2.getPropertyNamespaces("testType2").size()),
        () -> assertEquals(1, mds2.getPropertyNamespaces("testType3").size()),
        () -> assertEquals(0, emptyMds.getPropertyNamespaces("testType").size()),
        () -> assertTrue(mds1.getPropertyNamespaces("testType").contains("testNamespace")),
        () -> assertTrue(mds2.getPropertyNamespaces("testType2").contains("testNamespace")),
        () -> assertTrue(mds2.getPropertyNamespaces("testType2").contains("testNamespace2")));
  }

  @Test
  void ensureNamespace() throws ExecutionException, InterruptedException {
    emptyMds.ensureNamespace("testType", "testNamespace");
    emptyMds.ensureNamespace("testType", "testNamespace2");
    emptyMds.ensureNamespace("testType2", "testNamespace3");
    emptyMds.ensureNamespace("testType2", "testNamespace4");
    emptyMds.ensureNamespace("testType2", "testNamespace5");

    assertAll(
        () -> assertEquals(2, emptyMds.getPropertyNamespaces("testType").size()),
        () -> assertEquals(3, emptyMds.getPropertyNamespaces("testType2").size()),
        () -> assertTrue(emptyMds.getPropertyNamespaces("testType").contains("testNamespace")),
        () -> assertTrue(emptyMds.getPropertyNamespaces("testType").contains("testNamespace2")),
        () -> assertTrue(emptyMds.getPropertyNamespaces("testType2").contains("testNamespace3")),
        () -> assertTrue(emptyMds.getPropertyNamespaces("testType2").contains("testNamespace4")),
        () -> assertTrue(emptyMds.getPropertyNamespaces("testType2").contains("testNamespace5")),
        () -> assertFalse(emptyMds.getPropertyNamespaces("testType").contains("testNamespace5")));
  }
}
