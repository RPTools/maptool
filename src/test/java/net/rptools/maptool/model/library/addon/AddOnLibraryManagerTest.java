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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.common.eventbus.Subscribe;
import java.net.URI;
import java.net.URL;
import java.net.URLConnection;
import java.net.URLStreamHandler;
import java.util.ArrayList;
import java.util.List;
import net.rptools.maptool.client.script.javascript.JSScriptEngine;
import net.rptools.maptool.client.script.javascript.JSScriptEngine.ContextType;
import net.rptools.maptool.events.MapToolEventBus;
import net.rptools.maptool.model.library.AddOnsAddedEvent;
import net.rptools.maptool.model.library.AddOnsRemovedEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Registering and removing add-on libraries. */
class AddOnLibraryManagerTest {

  /** Collects the add-on events that are posted. */
  public static class EventCollector {
    final List<AddOnsAddedEvent> added = new ArrayList<>();
    final List<AddOnsRemovedEvent> removed = new ArrayList<>();

    @Subscribe
    public void onAdded(AddOnsAddedEvent event) {
      added.add(event);
    }

    @Subscribe
    public void onRemoved(AddOnsRemovedEvent event) {
      removed.add(event);
    }
  }

  private AddOnLibraryManager manager;
  private AddOnTestLibrary.MapToolMocks mocks;
  private EventCollector events;
  private final List<AddOnTestLibrary> libraries = new ArrayList<>();

  @BeforeEach
  void setUp() {
    mocks = AddOnTestLibrary.mockMapTool(true);
    JSScriptEngine.getInstance().resetContexts();
    manager = new AddOnLibraryManager();
    events = new EventCollector();
    new MapToolEventBus().getMainEventBus().register(events);
  }

  @AfterEach
  void tearDown() {
    new MapToolEventBus().getMainEventBus().unregister(events);
    libraries.forEach(AddOnTestLibrary::close);
    JSScriptEngine.getInstance().resetContexts();
    mocks.close();
  }

  private AddOnTestLibrary create(String base) {
    var library =
        AddOnTestLibrary.builder(AddOnTestLibrary.uniqueNamespace(base))
            .file("public/a.js", "1;")
            .build();
    libraries.add(library);
    return library;
  }

  private static void awaitAddOnContext(AddOnTestLibrary lib) {
    AddOnTestLibrary.await(
        "the add-on's JavaScript context",
        () ->
            JSScriptEngine.getInstance()
                .getContext("addon:" + lib.namespace(), ContextType.AddOn)
                .isPresent());
  }

  private static URL libUrl(String host, String path) throws Exception {
    return URL.of(
        new URI("lib://" + host + path),
        new URLStreamHandler() {
          @Override
          protected URLConnection openConnection(URL u) {
            throw new UnsupportedOperationException();
          }
        });
  }

  @Test
  void aRegisteredLibraryCanBeFound() {
    var lib = create("find");

    manager.registerLibrary(lib.library());

    assertTrue(manager.namespaceRegistered(lib.namespace()));
    assertSame(lib.library(), manager.getLibrary(lib.namespace()));
    assertEquals(List.of(lib.library()), manager.getLibraries());
  }

  @Test
  void unknownNamespacesAreNotRegistered() {
    assertFalse(manager.namespaceRegistered("test.nothing.here"));
    assertNull(manager.getLibrary("test.nothing.here"));
    assertTrue(manager.getLibraries().isEmpty());
  }

  @Test
  void namespaceLookupIgnoresCase() {
    var lib = create("Case");

    manager.registerLibrary(lib.library());

    assertTrue(manager.namespaceRegistered(lib.namespace().toUpperCase()));
    assertSame(lib.library(), manager.getLibrary(lib.namespace().toUpperCase()));
  }

  @Test
  void registeringTheSameNamespaceTwiceIsRejected() {
    var lib = create("dup");
    manager.registerLibrary(lib.library());
    var other =
        AddOnTestLibrary.builder(lib.namespace().toUpperCase()).file("public/b.js", "2;").build();
    libraries.add(other);

    assertThrows(IllegalStateException.class, () -> manager.registerLibrary(other.library()));

    assertSame(lib.library(), manager.getLibrary(lib.namespace()));
  }

  @Test
  void registeringInitializesTheLibrary() {
    var lib =
        AddOnTestLibrary.builder(AddOnTestLibrary.uniqueNamespace("init"))
            .file("events/init.js", "var ranInit = true;")
            .event("onInit", "events/init.js", "")
            .build();
    libraries.add(lib);

    manager.registerLibrary(lib.library());

    // The add-on's own JavaScript context exists once it has been initialized.
    awaitAddOnContext(lib);
  }

  @Test
  void registeringPostsAnAddedEvent() {
    var lib = create("added");

    manager.registerLibrary(lib.library());

    assertEquals(1, events.added.size());
    var infos = events.added.get(0).addOns();
    assertEquals(1, infos.size());
    assertEquals(lib.namespace(), infos.iterator().next().namespace());
    assertTrue(events.removed.isEmpty());
  }

  @Test
  void deregisteringRemovesTheLibraryAndCleansItUp() {
    var lib = create("dereg");
    manager.registerLibrary(lib.library());
    var contextName = "addon:" + lib.namespace();
    awaitAddOnContext(lib);

    manager.deregisterLibrary(lib.namespace().toUpperCase());

    assertFalse(manager.namespaceRegistered(lib.namespace()));
    assertTrue(JSScriptEngine.getInstance().getContext(contextName, ContextType.AddOn).isEmpty());
    assertEquals(1, events.removed.size());
    assertEquals(lib.namespace(), events.removed.get(0).addOns().iterator().next().namespace());
  }

  @Test
  void deregisteringAnUnknownNamespaceDoesNothing() {
    manager.deregisterLibrary("test.unknown");

    assertTrue(events.removed.isEmpty());
  }

  @Test
  void removeAllLibrariesClearsEverythingAndPostsOneEvent() {
    var a = create("all-a");
    var b = create("all-b");
    manager.registerLibrary(a.library());
    manager.registerLibrary(b.library());
    awaitAddOnContext(a);
    awaitAddOnContext(b);

    manager.removeAllLibraries();

    assertTrue(manager.getLibraries().isEmpty());
    assertEquals(1, events.removed.size());
    assertEquals(2, events.removed.get(0).addOns().size());
    for (var lib : List.of(a, b)) {
      assertTrue(
          JSScriptEngine.getInstance()
              .getContext("addon:" + lib.namespace(), ContextType.AddOn)
              .isEmpty());
    }
  }

  @Test
  void removeAllLibrariesWithNoLibrariesPostsNothing() {
    manager.removeAllLibraries();

    assertTrue(events.removed.isEmpty());
  }

  @Test
  void libUrlsAreHandledForRegisteredNamespacesOnly() throws Exception {
    var lib = create("url");
    manager.registerLibrary(lib.library());

    assertTrue(manager.handles(libUrl(lib.namespace(), "/a.js")));
    assertSame(lib.library(), manager.getLibrary(libUrl(lib.namespace(), "/a.js")));
    assertFalse(manager.handles(libUrl("test.unregistered", "/a.js")));
    assertNull(manager.getLibrary(libUrl("test.unregistered", "/a.js")));
  }

  @Test
  void otherProtocolsAreNotHandled() throws Exception {
    var lib = create("proto");
    manager.registerLibrary(lib.library());

    var other =
        URL.of(
            new URI("http://" + lib.namespace() + "/a.js"),
            new URLStreamHandler() {
              @Override
              protected URLConnection openConnection(URL u) {
                throw new UnsupportedOperationException();
              }
            });
    assertFalse(manager.handles(other));
    assertNull(manager.getLibrary(other));
  }

  @Test
  void legacyEventTargetsAreTheLibrariesHandlingTheEvent() throws Exception {
    var handler =
        AddOnTestLibrary.builder(AddOnTestLibrary.uniqueNamespace("legacy"))
            .legacyEvent("onChangeToken", "handler")
            .build();
    libraries.add(handler);
    var other = create("legacy-other");
    manager.registerLibrary(handler.library());
    manager.registerLibrary(other.library());

    var targets = manager.getLegacyEventTargets("onChangeToken").get();

    assertEquals(1, targets.size());
    assertNotNull(targets.iterator().next());
    assertTrue(targets.contains(handler.library()));
  }
}
