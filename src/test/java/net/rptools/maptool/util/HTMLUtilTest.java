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
package net.rptools.maptool.util;

import static org.junit.jupiter.api.Assertions.*;

import org.fife.ui.rsyntaxtextarea.SyntaxConstants;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;

class HTMLUtilTest {

  @Test
  @DisplayName("markDownToHtml renders basic Markdown")
  void testMarkDownToHtmlBasic() {
    assertEquals("<h1>Title</h1>\n", HTMLUtil.markDownToHtml("# Title"));
    assertEquals(
        "<p><strong>bold</strong> and <em>italic</em></p>\n",
        HTMLUtil.markDownToHtml("**bold** and *italic*"));
  }

  @Test
  @DisplayName("markDownToHtml supports the strikethrough extension")
  void testMarkDownToHtmlStrikethrough() {
    assertEquals("<p><del>gone</del></p>\n", HTMLUtil.markDownToHtml("~~gone~~"));
  }

  @Test
  @DisplayName("markDownToHtml supports the tables extension")
  void testMarkDownToHtmlTable() {
    String html = HTMLUtil.markDownToHtml("| A | B |\n|---|---|\n| 1 | 2 |\n");
    assertTrue(html.contains("<table>"), html);
    assertTrue(html.contains("<th>A</th>"), html);
    assertTrue(html.contains("<td>2</td>"), html);
  }

  @Test
  @DisplayName("markDownToHtml returns an empty string for empty input")
  void testMarkDownToHtmlEmpty() {
    assertEquals("", HTMLUtil.markDownToHtml(""));
  }

  @ParameterizedTest
  @NullAndEmptySource
  @DisplayName("htmlize returns an empty string for null or empty input")
  void testHtmlizeNullOrEmpty(String input) {
    assertEquals("", HTMLUtil.htmlize(input, SyntaxConstants.SYNTAX_STYLE_NONE));
    assertEquals("", HTMLUtil.htmlize(input, SyntaxConstants.SYNTAX_STYLE_HTML));
    assertEquals("", HTMLUtil.htmlize(input, SyntaxConstants.SYNTAX_STYLE_MARKDOWN));
  }

  @Test
  @DisplayName("htmlize converts plain text line breaks to HTML")
  void testHtmlizePlainText() {
    assertEquals("no breaks", HTMLUtil.htmlize("no breaks", SyntaxConstants.SYNTAX_STYLE_NONE));
    assertEquals(
        "line1\n<br>\nline2", HTMLUtil.htmlize("line1\nline2", SyntaxConstants.SYNTAX_STYLE_NONE));
    assertEquals(
        "para1<p>para2", HTMLUtil.htmlize("para1\n\npara2", SyntaxConstants.SYNTAX_STYLE_NONE));
  }

  @Test
  @DisplayName("htmlize returns HTML input unchanged")
  void testHtmlizeHtml() {
    String html = "<b>bold</b>\n<i>italic</i>";
    assertEquals(html, HTMLUtil.htmlize(html, SyntaxConstants.SYNTAX_STYLE_HTML));
  }

  @Test
  @DisplayName("htmlize renders Markdown input")
  void testHtmlizeMarkdown() {
    assertEquals(
        "<p><strong>bold</strong></p>\n",
        HTMLUtil.htmlize("**bold**", SyntaxConstants.SYNTAX_STYLE_MARKDOWN));
  }

  @Test
  @DisplayName("htmlize returns input unchanged for unsupported syntax styles")
  void testHtmlizeUnsupportedType() {
    String input = "int x = 1;\nreturn x;";
    assertEquals(input, HTMLUtil.htmlize(input, SyntaxConstants.SYNTAX_STYLE_JAVA));
  }
}
