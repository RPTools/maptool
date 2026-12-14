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
package net.rptools.maptool.client.script.javascript;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import net.rptools.maptool.client.script.javascript.JSScriptEngine.ContextType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * Add-on libraries put their contexts into the engine from the common pool while they initialize,
 * and macros reach the same engine from the thread they run on.
 */
@Timeout(120)
class JSScriptEngineConcurrencyTest {
  private final JSScriptEngine engine = JSScriptEngine.getInstance();

  @AfterEach
  void tearDown() {
    engine.resetContexts();
  }

  @Test
  void contextsCanBeAddedFromTwoThreadsAtOnce() throws Exception {
    var stop = new AtomicBoolean();
    var background =
        CompletableFuture.runAsync(
            () -> {
              for (int i = 0; !stop.get(); i++) {
                engine.putContext("addon:test.background" + (i % 10), ContextType.AddOn, true);
              }
            });

    try {
      for (int i = 0; i < 40; i++) {
        engine.ensureContext("addon:test.foreground" + i, ContextType.AddOn, true);
      }
    } finally {
      stop.set(true);
      background.get();
    }

    for (int i = 0; i < 40; i++) {
      assertTrue(engine.getContext("addon:test.foreground" + i, ContextType.AddOn).isPresent());
    }
    assertEquals(
        10,
        java.util.stream.IntStream.range(0, 10)
            .filter(
                i -> engine.getContext("addon:test.background" + i, ContextType.AddOn).isPresent())
            .count());
  }
}
