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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.URI;
import java.net.URL;
import java.net.URLConnection;
import java.net.URLStreamHandler;
import java.nio.charset.StandardCharsets;
import net.rptools.maptool.model.library.LibraryNotValidException;
import net.rptools.maptool.model.library.LibraryNotValidException.Reason;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** What a {@code lib://} URL can reach in an add-on, which is only the {@code public/} files. */
class AddOnLibraryUriTest {
  private AddOnTestLibrary testLibrary;

  @AfterEach
  void tearDown() {
    if (testLibrary != null) {
      testLibrary.close();
    }
  }

  private AddOnLibrary create(boolean allowsUriAccess) {
    testLibrary =
        AddOnTestLibrary.builder(AddOnTestLibrary.uniqueNamespace("uri"))
            .allowsUriAccess(allowsUriAccess)
            .file("public/hello.js", "var hello = 1;")
            .file("public/sub/data.txt", "text data")
            .file("private/secret.js", "var secret = 1;")
            .file("modules/index.mjs", "export const a = 1;")
            .file("mtscript/macro.mts", "[r: 1]")
            .build();
    return testLibrary.library();
  }

  private URL url(String path) throws Exception {
    // The lib protocol handler can only be installed once for the whole JVM, which MapTool does at
    // startup. A handler that never opens a connection is all these tests need.
    return URL.of(
        new URI("lib://" + testLibrary.namespace() + "/" + path),
        new URLStreamHandler() {
          @Override
          protected URLConnection openConnection(URL u) {
            throw new UnsupportedOperationException();
          }
        });
  }

  @Test
  void publicFilesExistWhenUriAccessIsAllowed() throws Exception {
    var library = create(true);

    assertTrue(library.locationExists(url("hello.js")).get());
    assertTrue(library.locationExists(url("sub/data.txt")).get());
    assertFalse(library.locationExists(url("missing.js")).get());
  }

  @Test
  void onlyThePublicDirectoryIsAddressable() throws Exception {
    var library = create(true);

    // The public/ prefix is what the URL path maps onto, so these are not reachable.
    assertFalse(library.locationExists(url("private/secret.js")).get());
    assertFalse(library.locationExists(url("modules/index.mjs")).get());
    assertFalse(library.locationExists(url("public/hello.js")).get());
    assertFalse(library.locationExists(url("mtscript/macro.mts")).get());
    assertFalse(library.locationExists(url("secret.js")).get());
  }

  @Test
  void moduleFilesAreNotReadableThroughAUrl() throws Exception {
    var library = create(true);

    assertThrows(IOException.class, () -> library.readAsString(url("modules/index.mjs")));
    assertThrows(IOException.class, () -> library.read(url("modules/index.mjs")));
  }

  @Test
  void locationExistsRequiresUriAccess() throws Exception {
    var library = create(false);

    var e =
        assertThrows(LibraryNotValidException.class, () -> library.locationExists(url("hello.js")));
    assertEquals(Reason.MISSING_PERMISSIONS, e.getReason());
  }

  @Test
  void readingRequiresUriAccess() throws Exception {
    var library = create(false);

    assertEquals(
        Reason.MISSING_PERMISSIONS,
        assertThrows(LibraryNotValidException.class, () -> library.readAsString(url("hello.js")))
            .getReason());
    assertEquals(
        Reason.MISSING_PERMISSIONS,
        assertThrows(LibraryNotValidException.class, () -> library.read(url("hello.js")))
            .getReason());
  }

  @Test
  void isAssetDoesNotNeedUriAccess() throws Exception {
    var library = create(false);

    assertTrue(library.isAsset(url("hello.js")).get());
    assertFalse(library.isAsset(url("private/secret.js")).get());
  }

  @Test
  void assetKeyIsFoundForPublicFilesOnly() throws Exception {
    var library = create(false);

    assertTrue(library.getAssetKey(url("hello.js")).get().isPresent());
    assertTrue(library.getAssetKey(url("missing.js")).get().isEmpty());
    assertTrue(library.getAssetKey(url("modules/index.mjs")).get().isEmpty());
  }

  @Test
  void textFilesCanBeReadAsStrings() throws Exception {
    var library = create(true);

    assertEquals("var hello = 1;", library.readAsString(url("hello.js")).get());
    assertEquals("text data", library.readAsString(url("sub/data.txt")).get());
  }

  @Test
  void filesCanBeReadAsStreams() throws Exception {
    var library = create(true);

    try (var in = library.read(url("hello.js")).get()) {
      assertEquals("var hello = 1;", new String(in.readAllBytes(), StandardCharsets.UTF_8));
    }
  }

  @Test
  void readingAMissingFileFails() throws Exception {
    var library = create(true);

    assertThrows(IOException.class, () -> library.readAsString(url("missing.js")));
    assertThrows(IOException.class, () -> library.read(url("missing.js")));
  }
}
