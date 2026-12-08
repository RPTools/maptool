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

import com.formdev.flatlaf.util.UIScale;
import java.awt.*;
import java.awt.font.TextAttribute;
import java.io.Serial;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import javax.swing.*;
import javax.swing.text.*;
import javax.swing.text.html.HTML;
import javax.swing.text.html.HTMLDocument;
import javax.swing.text.html.StyleSheet;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

public class HTMLPanelRenderer extends JTextPane {
  @Serial private static final long serialVersionUID = -7535450508528232780L;
  private static final Logger log = LogManager.getLogger(HTMLPanelRenderer.class);
  private static final float FALLBACK_HEADING_SIZE = 15f;
  private static final float FALLBACK_BODY_SIZE = 15f;
  private final String CSS_HEADING_FONT_ATTRIBUTES;
  private final String CSS_BODY_FONT_ATTRIBUTES;

  {
    Map<TextAttribute, Object> headingFontAttributes = new HashMap<>();
    Map<TextAttribute, Object> bodyFontAttributes = new HashMap<>();
    headingFontAttributes.put(TextAttribute.SIZE, FALLBACK_HEADING_SIZE);
    headingFontAttributes.put(TextAttribute.WIDTH, TextAttribute.WEIGHT_MEDIUM);
    headingFontAttributes.put(TextAttribute.FAMILY, Font.SERIF);
    bodyFontAttributes.put(TextAttribute.SIZE, FALLBACK_BODY_SIZE);
    bodyFontAttributes.put(TextAttribute.WIDTH, TextAttribute.WEIGHT_REGULAR);
    bodyFontAttributes.put(TextAttribute.FAMILY, Font.PLAIN);

    final Font headingFont =
        Objects.requireNonNullElse(
            UIManager.getDefaults().getFont("h4.font"), new Font(headingFontAttributes));

    //noinspection unchecked
    headingFontAttributes = (Map<TextAttribute, Object>) headingFont.getAttributes();
    final Font bodyFont =
        Objects.requireNonNullElse(
            UIManager.getDefaults().getFont("defaultFont"), new Font(bodyFontAttributes));

    //noinspection unchecked
    bodyFontAttributes = (Map<TextAttribute, Object>) bodyFont.getAttributes();
    final String headingFontColour =
        String.format("#%06x", new Color(0.37f, 0.05f, 0.1f).getRGB() & 0x00FFFFFF);
    final int headingFontWeight =
        (int)
            (400
                * ((Number)
                        Objects.requireNonNullElse(
                            headingFontAttributes.get(TextAttribute.WEIGHT), 1.3f))
                    .floatValue());
    final String headingFontFamily = (String) headingFontAttributes.get(TextAttribute.FAMILY);
    final float headingFontSize =
        UIScale.computeFontScaleFactor(headingFont)
            * (float)
                Objects.requireNonNullElse(
                    headingFontAttributes.get(TextAttribute.SIZE), FALLBACK_HEADING_SIZE);
    final String bodyFontColour = "#111";
    final float bodyFontSize =
        UIScale.computeFontScaleFactor(headingFont)
            * (float)
                Objects.requireNonNullElse(
                    bodyFontAttributes.get(TextAttribute.SIZE), FALLBACK_HEADING_SIZE);
    final int bodyFontWeight =
        (int)
            (400
                * ((Number)
                        Objects.requireNonNullElse(
                            bodyFontAttributes.get(TextAttribute.WEIGHT), 0.8f))
                    .floatValue());
    final String bodyFontFamily = (String) bodyFontAttributes.get(TextAttribute.FAMILY);

    CSS_HEADING_FONT_ATTRIBUTES =
        String.format(
            "span.title {color: %s; font-weight: %d; font-family: %s; font-size: %fpt;}",
            headingFontColour, headingFontWeight, headingFontFamily, headingFontSize);
    CSS_BODY_FONT_ATTRIBUTES =
        String.format(
            "body {color: %s; font-weight: %d; font-family: %s; font-size: %fpt;}",
            bodyFontColour, bodyFontWeight, bodyFontFamily, bodyFontSize);
  }

  private final CellRendererPane rendererPane = new CellRendererPane();
  private final StyleSheet styleSheet;
  private Dimension size;

  public HTMLPanelRenderer() {
    setContentType("text/html");
    setEditable(false);
    setDoubleBuffered(false);

    styleSheet = ((HTMLDocument) getDocument()).getStyleSheet();
    styleSheet.addRule(CSS_HEADING_FONT_ATTRIBUTES);
    styleSheet.addRule(CSS_BODY_FONT_ATTRIBUTES);

    rendererPane.add(this);
    Document document = getDocument();

    // Use a little bit of black magic to get our images to display correctly
    HTMLPanelImageCache imageCache = new HTMLPanelImageCache();
    document.putProperty("imageCache", imageCache);
  }

  public void addStyleSheetRule(String rule) {
    styleSheet.addRule(rule);
  }

  public void attach(JComponent c) {
    c.add(rendererPane);
  }

  public void detach(JComponent c) {
    c.remove(rendererPane);
  }

  public Dimension setText(String t, int maxWidth, int maxHeight) {
    setText(t);
    setSize(maxWidth, maxHeight);
    size = getPreferredSize();
    size.width = Math.min(size.width, maxWidth);
    return size;
  }

  public void render(Graphics g, int x, int y) {
    rendererPane.paintComponent(g, this, null, x, y, size.width, size.height);
  }

  @Override
  public boolean contains(Point p) {
    return super.contains(p.x - getX(), p.y - getY());
  }

  public void clickAt(Point p) {
    Point localPoint = new Point(p.x - getX(), p.y - getY());
    Desktop desktop = java.awt.Desktop.getDesktop();
    Document doc = getDocument();
    int pos = viewToModel2D(localPoint);

    if (pos >= 0) {
      HTMLDocument hdoc = (HTMLDocument) doc;
      HTMLDocument.RunElement el = (HTMLDocument.RunElement) hdoc.getCharacterElement(pos);

      String href = null;
      for (Object name : Collections.list(el.getAttributeNames())) {
        Object value = el.getAttribute(name);
        if (value instanceof SimpleAttributeSet sas) {
          href = (String) sas.getAttribute(HTML.Attribute.HREF);
        }
      }

      if (href != null) {
        try {
          java.net.URI uri = new java.net.URI(href);
          desktop.browse(uri);
        } catch (Exception ev) {
          log.error("Unexpected error browsing link {}", href, ev);
        }
      }
    }
  }
}
