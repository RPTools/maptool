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

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import net.rptools.maptool.model.Asset.Type;
import net.rptools.maptool.model.AssetManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

/** Importing an add-on from a {@code .mtlib} zip file. */
class AddOnLibraryImporterTest {
  @TempDir Path tempDir;

  private final List<AddOnLibrary> imported = new ArrayList<>();
  private String namespace;

  @BeforeEach
  void setUp() {
    // Keep the imported assets out of the user's asset cache.
    AssetManager.setUsePersistentCache(false);
    namespace = AddOnTestLibrary.uniqueNamespace("importer");
  }

  @AfterEach
  void tearDown() throws Exception {
    // Collect every key before removing any, as imports of the same file share their assets.
    var keys = new java.util.HashSet<net.rptools.lib.MD5Key>();
    for (var library : imported) {
      for (var path : library.getAllFiles().get()) {
        var value = library.readFile(path).get();
        if (!value.isUndefined()) {
          keys.add(value.asAsset().getMD5Key());
        }
      }
      keys.add(library.getAssetKey());
    }
    keys.forEach(AssetManager::removeAsset);
    AssetManager.setUsePersistentCache(true);
  }

  private String libraryJson() {
    return """
    {"name": "Importer test", "version": "2.3.4", "namespace": "%s",
     "website": "https://example.com", "gitUrl": "https://example.com/git",
     "authors": ["Alice", "Bob"], "license": "MIT", "description": "A long description",
     "shortDescription": "Short", "allowsUriAccess": true}
    """
        .formatted(namespace);
  }

  private File zip(Map<String, byte[]> entries) throws IOException {
    File file = tempDir.resolve("test.mtlib").toFile();
    try (var out = new ZipOutputStream(Files.newOutputStream(file.toPath()))) {
      for (var entry : entries.entrySet()) {
        out.putNextEntry(new ZipEntry(entry.getKey()));
        out.write(entry.getValue());
        out.closeEntry();
      }
    }
    return file;
  }

  private static byte[] bytes(String s) {
    return s.getBytes(StandardCharsets.UTF_8);
  }

  private AddOnLibrary importZip(Map<String, byte[]> entries) throws IOException {
    var library = new AddOnLibraryImporter().importFromFile(zip(entries));
    imported.add(library);
    return library;
  }

  private Map<String, byte[]> basicEntries() {
    var entries = new LinkedHashMap<String, byte[]>();
    entries.put("library.json", bytes(libraryJson()));
    return entries;
  }

  @Test
  void aZipWithoutLibraryJsonIsRejected() throws Exception {
    var entries = new LinkedHashMap<String, byte[]>();
    entries.put("library/public/a.js", bytes("var a;"));
    File file = zip(entries);

    var e = assertThrows(IOException.class, () -> new AddOnLibraryImporter().importFromFile(file));
    assertTrue(e.getMessage().contains(file.getPath()), e.getMessage());
  }

  @Test
  void libraryInfoComesFromLibraryJson() throws Exception {
    var library = importZip(basicEntries());

    var info = library.getLibraryInfo().get();
    assertEquals("Importer test", info.name());
    assertEquals(namespace, info.namespace());
    assertEquals("2.3.4", info.version());
    assertEquals("https://example.com", info.website());
    assertEquals("https://example.com/git", info.gitUrl());
    assertEquals(List.of("Alice", "Bob"), List.of(info.authors()));
    assertEquals("MIT", info.license());
    assertEquals("A long description", info.description());
    assertEquals("Short", info.shortDescription());
    assertTrue(info.allowsUrlAccess());
  }

  @Test
  void theLibraryDirectoryPrefixIsStripped() throws Exception {
    var entries = basicEntries();
    entries.put("library/public/a.js", bytes("var a = 1;"));
    entries.put("library/modules/index.mjs", bytes("export const x = 1;"));
    entries.put("library/mtscript/m.mts", bytes("[r: 1]"));
    entries.put("outside.txt", bytes("not content"));

    var library = importZip(entries);

    var files = library.getAllFiles().get();
    assertTrue(files.contains("public/a.js"), files.toString());
    assertTrue(files.contains("modules/index.mjs"), files.toString());
    assertTrue(files.contains("mtscript/m.mts"), files.toString());
    assertFalse(files.contains("library/public/a.js"), files.toString());
    assertFalse(files.contains("outside.txt"), files.toString());
  }

  @Test
  void rootFilesAreCopiedToTheMetadataDirectory() throws Exception {
    var entries = basicEntries();
    entries.put("README.md", bytes("# Read me"));

    var library = importZip(entries);

    var files = library.getAllFiles().get();
    assertTrue(files.contains("metadata/README.md"), files.toString());
    assertTrue(files.contains("metadata/library.json"), files.toString());
  }

  @Test
  void javaScriptFilesAreJavaScriptAssetsWithTheirContent() throws Exception {
    var entries = basicEntries();
    entries.put("library/public/a.js", bytes("var a = 'héllo';"));

    var library = importZip(entries);

    var asset = library.readFile("public/a.js").get().asAsset();
    assertEquals(Type.JAVASCRIPT, asset.getType());
    assertTrue(asset.getType().isStringType());
    assertEquals("var a = 'héllo';", asset.getDataAsString());
  }

  @Test
  void eventsAreLoadedFromEventsJson() throws Exception {
    var entries = basicEntries();
    entries.put(
        "events.json",
        bytes(
            """
            {"events": [{"name": "onInit", "js": "events/init.js", "mts": "onInit"}],
             "legacyEvents": [{"name": "onChangeToken", "mts": "legacyHandler"}]}
            """));

    var library = importZip(entries);

    assertEquals(
        "legacyHandler", library.getLegacyEventHandlerName("onChangeToken").get().orElseThrow());
    assertTrue(library.getLegacyEvents().contains("onChangeToken"));
  }

  @Test
  void importingTheSameFileTwiceGivesTheSameAssetKey() throws Exception {
    var first = importZip(basicEntries());
    var second = importZip(basicEntries());

    assertEquals(first.getAssetKey(), second.getAssetKey());
  }

  @Test
  void javaScriptModuleFilesAreStoredAsText() throws Exception {
    var entries = basicEntries();
    entries.put("library/modules/index.mjs", bytes("export const x = 1;"));

    var library = importZip(entries);

    var asset = library.readFile("modules/index.mjs").get().asAsset();
    // Imported as a string type, so the module's source is readable. Which Type it gets is pinned
    // in the test below.
    assertTrue(asset.getType().isStringType(), asset.getType().toString());
    assertEquals("export const x = 1;", asset.getDataAsString());
  }

  @Timeout(60)
  @Test
  void moduleFilesAreJavaScriptAssets() throws Exception {
    var entries = basicEntries();
    entries.put("library/modules/index.mjs", bytes("export const x = 1;"));
    entries.put("library/modules/matlab.mjs", bytes("% looks like matlab\nfunction x()\n"));

    var library = importZip(entries);

    // Tika detects these as JavaScript today. A module file that is empty is the case that is not
    // covered here, see the comment above.
    for (var path : List.of("modules/index.mjs", "modules/matlab.mjs")) {
      assertEquals(Type.JAVASCRIPT, library.readFile(path).get().asAsset().getType(), path);
    }
  }
}
