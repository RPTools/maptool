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

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import net.rptools.lib.MD5Key;
import net.rptools.maptool.client.MapTool;
import net.rptools.maptool.client.MapToolClient;
import net.rptools.maptool.client.MapToolLineParser;
import net.rptools.maptool.model.Asset;
import net.rptools.maptool.model.Asset.Type;
import net.rptools.maptool.model.AssetManager;
import net.rptools.maptool.model.library.proto.AddOnLibraryDto;
import net.rptools.maptool.model.library.proto.AddOnLibraryEventsDto;
import net.rptools.maptool.model.library.proto.AddOnStatSheetsDto;
import net.rptools.maptool.model.library.proto.AddonSlashCommandsDto;
import net.rptools.maptool.model.library.proto.MTScriptPropertiesDto;
import net.rptools.maptool.server.ServerCommand;
import org.javatuples.Pair;
import org.mockito.Mockito;

/**
 * Builds in-memory {@link AddOnLibrary} instances for tests.
 *
 * <p>The assets are held by the {@link AssetManager} in memory only, so nothing is written to the
 * user's asset cache. Close the library to remove its assets again. Each namespace is unique, as
 * the add-on data store is shared by the whole test run.
 */
public final class AddOnTestLibrary implements AutoCloseable {
  private static final AtomicInteger counter = new AtomicInteger();

  private final AddOnLibrary library;
  private final String namespace;
  private final List<MD5Key> assetKeys;

  private AddOnTestLibrary(AddOnLibrary library, String namespace, List<MD5Key> assetKeys) {
    this.library = library;
    this.namespace = namespace;
    this.assetKeys = assetKeys;
  }

  /**
   * Returns a namespace no other test uses.
   *
   * @param base the start of the namespace.
   * @return the unique namespace.
   */
  public static String uniqueNamespace(String base) {
    return "test." + base + counter.incrementAndGet();
  }

  /**
   * Replaces the client and parser {@link MapTool} holds with mocks, and puts the originals back
   * when closed. Add-on data is stored on other threads, so the replacement has to be visible to
   * every thread, which a Mockito static mock is not.
   */
  public static final class MapToolMocks implements AutoCloseable {
    private final Object originalClient;
    private final Object originalParser;
    private final MapToolClient client;
    private final MapToolLineParser parser;
    private final ServerCommand serverCommand;

    private MapToolMocks(boolean macroTrusted) {
      client = Mockito.mock(MapToolClient.class);
      serverCommand = Mockito.mock(ServerCommand.class);
      Mockito.when(client.getServerCommand()).thenReturn(serverCommand);
      parser = Mockito.mock(MapToolLineParser.class);
      Mockito.when(parser.isMacroTrusted()).thenReturn(macroTrusted);
      originalClient = swap("client", client);
      originalParser = swap("parser", parser);
    }

    public MapToolClient client() {
      return client;
    }

    public MapToolLineParser parser() {
      return parser;
    }

    public ServerCommand serverCommand() {
      return serverCommand;
    }

    private static Object swap(String fieldName, Object value) {
      try {
        Field field = MapTool.class.getDeclaredField(fieldName);
        field.setAccessible(true);
        Object original = field.get(null);
        field.set(null, value);
        return original;
      } catch (ReflectiveOperationException e) {
        throw new IllegalStateException(e);
      }
    }

    @Override
    public void close() {
      swap("client", originalClient);
      swap("parser", originalParser);
    }
  }

  /**
   * Gives {@link MapTool} a mock client and parser, as there is no running client in a test.
   *
   * @param macroTrusted what {@code MapTool.getParser().isMacroTrusted()} returns.
   * @return the mocks; close them when the test ends.
   */
  public static MapToolMocks mockMapTool(boolean macroTrusted) {
    return new MapToolMocks(macroTrusted);
  }

  /**
   * Waits for something that happens on another thread. {@code AddOnLibrary.initialize()} returns
   * before the add-on's JavaScript has necessarily run, as only part of its work is waited for.
   *
   * @param what a description for the failure message.
   * @param condition the condition to wait for.
   */
  public static void await(String what, BooleanSupplier condition) {
    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
    while (!condition.getAsBoolean()) {
      if (System.nanoTime() > deadline) {
        throw new AssertionError("Timed out waiting for " + what);
      }
      try {
        Thread.sleep(10);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        throw new AssertionError("Interrupted waiting for " + what, e);
      }
    }
  }

  public static Builder builder(String namespace) {
    return new Builder(namespace);
  }

  public AddOnLibrary library() {
    return library;
  }

  public String namespace() {
    return namespace;
  }

  @Override
  public void close() {
    for (var key : assetKeys) {
      AssetManager.removeAsset(key);
    }
    AssetManager.setUsePersistentCache(true);
  }

  public static final class Builder {
    private final String namespace;
    private String name = "Test add-on";
    private boolean allowsUriAccess = false;
    private final Map<String, String> files = new LinkedHashMap<>();
    private final Map<String, Pair<String, String>> events = new LinkedHashMap<>();
    private final Map<String, String> legacyEvents = new LinkedHashMap<>();

    private Builder(String namespace) {
      this.namespace = namespace;
    }

    public Builder name(String name) {
      this.name = name;
      return this;
    }

    public Builder allowsUriAccess(boolean allows) {
      this.allowsUriAccess = allows;
      return this;
    }

    /** Adds a text file at a path within the add-on's {@code library/} directory. */
    public Builder file(String path, String content) {
      files.put(path, content);
      return this;
    }

    /** Sets the JavaScript and MacroScript handlers for an event; either may be empty. */
    public Builder event(String eventName, String js, String mts) {
      events.put(eventName, Pair.with(js, mts));
      return this;
    }

    public Builder legacyEvent(String eventName, String mts) {
      legacyEvents.put(eventName, mts);
      return this;
    }

    public AddOnTestLibrary build() {
      AssetManager.setUsePersistentCache(false);
      Map<String, Pair<MD5Key, Type>> pathAssetMap = new HashMap<>();
      List<MD5Key> keys = new ArrayList<>();
      for (var entry : files.entrySet()) {
        String path = entry.getKey();
        byte[] bytes = entry.getValue().getBytes(StandardCharsets.UTF_8);
        boolean script = path.endsWith(".js") || path.endsWith(".mjs");
        Type type = script ? Type.JAVASCRIPT : Type.TEXT;
        Asset asset = type.getFactory().apply(namespace + "/" + path, bytes);
        AssetManager.putAsset(asset);
        keys.add(asset.getMD5Key());
        pathAssetMap.put(path, Pair.with(asset.getMD5Key(), type));
      }

      var eventsDto = AddOnLibraryEventsDto.newBuilder();
      events.forEach(
          (eventName, handlers) ->
              eventsDto.addEvents(
                  AddOnLibraryEventsDto.Events.newBuilder()
                      .setName(eventName)
                      .setJs(handlers.getValue0())
                      .setMts(handlers.getValue1())));
      legacyEvents.forEach(
          (eventName, mts) ->
              eventsDto.addLegacyEvents(
                  AddOnLibraryEventsDto.Events.newBuilder().setName(eventName).setMts(mts)));

      var library =
          AddOnLibrary.fromDto(
              new MD5Key((namespace + "-library").getBytes(StandardCharsets.UTF_8)),
              AddOnLibraryDto.newBuilder()
                  .setName(name)
                  .setVersion("1.0.0")
                  .setNamespace(namespace)
                  .setAllowsUriAccess(allowsUriAccess)
                  .build(),
              MTScriptPropertiesDto.getDefaultInstance(),
              eventsDto.build(),
              AddOnStatSheetsDto.getDefaultInstance(),
              AddonSlashCommandsDto.getDefaultInstance(),
              pathAssetMap);
      return new AddOnTestLibrary(library, namespace, keys);
    }
  }
}
