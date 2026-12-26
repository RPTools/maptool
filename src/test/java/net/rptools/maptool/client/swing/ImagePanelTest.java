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
package net.rptools.maptool.client.swing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.awt.image.BufferedImage;
import java.util.Set;
import java.util.TreeSet;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;

public class ImagePanelTest {
  @Test
  void onlyVisibleImagesAreDecorated() throws Exception {
    SwingUtilities.invokeAndWait(
        () -> {
          var decorated = new TreeSet<Integer>();
          var model = mock(ImagePanelModel.class);
          when(model.getImageCount()).thenReturn(100);
          when(model.getDecorations(anyInt()))
              .thenAnswer(
                  invocation -> {
                    decorated.add(invocation.getArgument(0));
                    return null;
                  });

          var panel = new ImagePanel();
          panel.setShowCaptions(false);
          panel.setModel(model);
          panel.setSize(panel.getGridSize() + 20, 10_000);

          var image = new BufferedImage(100, 100, BufferedImage.TYPE_INT_ARGB);
          var g = image.createGraphics();
          g.setClip(0, 0, 100, 100);
          panel.paintComponent(g);
          g.dispose();

          assertEquals(Set.of(0, 1), decorated);
        });
  }
}
