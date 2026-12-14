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
package net.rptools.maptool.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import com.google.common.eventbus.Subscribe;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import net.rptools.maptool.events.MapToolEventBus;
import net.rptools.maptool.model.zones.GridChanged;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/** A zone's grid change is announced on the model thread. */
@Timeout(30)
public class ZoneModelThreadTest {
  private Object subscriber;

  @AfterEach
  void cleanUp() throws InterruptedException {
    if (subscriber != null) {
      new MapToolEventBus().getMainEventBus().unregister(subscriber);
    }
    ModelThread.useEventDispatchThread();
  }

  @Test
  void aNewGridIsAnnouncedOnTheDedicatedModelThread() throws Exception {
    ModelThread.useDedicatedThread();
    Zone zone = ModelThread.invokeAndWait(Zone::new);

    var announced = new CompletableFuture<String>();
    subscriber =
        new Object() {
          @Subscribe
          void gridChanged(GridChanged e) {
            if (e.zone() == zone) {
              announced.complete(Thread.currentThread().getName());
            }
          }
        };
    new MapToolEventBus().getMainEventBus().register(subscriber);

    var grid = new SquareGrid();
    ModelThread.invokeAndWait(
        () -> {
          zone.setGrid(grid);
          return null;
        });

    assertEquals(ModelThread.THREAD_NAME, announced.get(10, TimeUnit.SECONDS));
    assertSame(grid, zone.getGrid());
  }
}
