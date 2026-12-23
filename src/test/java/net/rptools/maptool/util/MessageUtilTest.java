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

import java.lang.reflect.Field;
import java.util.List;
import net.rptools.lib.MD5Key;
import net.rptools.maptool.client.MapTool;
import net.rptools.maptool.client.MapToolClient;
import net.rptools.maptool.model.Token;
import net.rptools.maptool.model.player.LocalPlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mockito;

public class MessageUtilTest {
  private MapToolClient originalClient;
  private LocalPlayer player;

  @BeforeEach
  void setUp() {
    // MessageUtil relies on global access to the current player, which requires installing a
    // mocked client.

    player = Mockito.mock(LocalPlayer.class);
    Mockito.when(player.getName()).thenReturn("test player");

    var client = Mockito.mock(MapToolClient.class);
    Mockito.when(client.getPlayer()).thenReturn(player);

    this.originalClient = MapTool.getClient();

    try {
      Field field = MapTool.class.getDeclaredField("client");
      field.setAccessible(true);
      field.set(null, client);
    } catch (ReflectiveOperationException e) {
      throw new IllegalStateException(e);
    }
  }

  @AfterEach
  void tearDown() {
    try {
      Field field = MapTool.class.getDeclaredField("client");
      field.setAccessible(true);
      field.set(null, originalClient);
    } catch (ReflectiveOperationException e) {
      throw new IllegalStateException(e);
    }
  }

  @ParameterizedTest
  @MethodSource("emitSource")
  void testGetFormattedEmit(String msg, String expected) {
    Mockito.when(player.isGM()).thenReturn(false);

    var result = MessageUtil.getFormattedEmit(msg);

    assertEquals(expected, result);
  }

  static List<Arguments> emitSource() {
    return List.of(
        Arguments.argumentSet("No HTML", "simple", "<div class='emit'>simple</div>"),
        Arguments.argumentSet(
            "Special characters in message", "quote: \"", "<div class='emit'>quote: \"</div>"),
        Arguments.argumentSet(
            "Nested HTML", "</div> Get me out!", "<div class='emit'></div> Get me out!</div>"));
  }

  @ParameterizedTest
  @MethodSource("emoteSource")
  void testGetFormattedEmote(String msg, String tokenName, String tokenImage, String expected) {
    Mockito.when(player.isGM()).thenReturn(false);

    var token = Mockito.mock(Token.class);
    Mockito.when(token.getName()).thenReturn(tokenName);
    Mockito.when(token.getPortraitImage()).thenReturn(new MD5Key(tokenImage));

    var result = MessageUtil.getFormattedEmote(msg, token);

    assertEquals(expected, result);
  }

  static List<Arguments> emoteSource() {
    return List.of(
        Arguments.argumentSet(
            "No HTML",
            "simple",
            "Dragon",
            "87f4e9bfa4f1f3db250b57b3599fa4e9",
            "<div class='emote'><table class='ava-msg'><tr valign='top'><td class='avatar'><img src=\"asset://87f4e9bfa4f1f3db250b57b3599fa4e9-40\" ></td><td class='message'>Dragon simple</td></tr></table></div>"),
        Arguments.argumentSet(
            "Special characters in message",
            "quote: \"",
            "Elf",
            "c4a499da1e97010b2ff20dcdb4e2054f",
            "<div class='emote'><table class='ava-msg'><tr valign='top'><td class='avatar'><img src=\"asset://c4a499da1e97010b2ff20dcdb4e2054f-40\" ></td><td class='message'>Elf quote: \"</td></tr></table></div>"),
        Arguments.argumentSet(
            "Nested HTML",
            "</div> Get me out!",
            "Eagle",
            "931c72c41be77a3b317cc6627c959f94",
            "<div class='emote'><table class='ava-msg'><tr valign='top'><td class='avatar'><img src=\"asset://931c72c41be77a3b317cc6627c959f94-40\" ></td><td class='message'>Eagle </div> Get me out!</td></tr></table></div>"),
        Arguments.argumentSet(
            "Nested HTML in token name",
            "simple",
            "</div> Eagle",
            "931c72c41be77a3b317cc6627c959f94",
            "<div class='emote'><table class='ava-msg'><tr valign='top'><td class='avatar'><img src=\"asset://931c72c41be77a3b317cc6627c959f94-40\" ></td><td class='message'>&lt;/div&gt; Eagle simple</td></tr></table></div>"));
  }

  @ParameterizedTest
  @MethodSource("saySource")
  void testGetFormattedSay(
      String msg,
      String tokenName,
      String tokenImage,
      boolean trusted,
      boolean isGM,
      String macroName,
      String macroSource,
      String expected) {
    Mockito.when(player.isGM()).thenReturn(isGM);

    var token = Mockito.mock(Token.class);
    Mockito.when(token.getName()).thenReturn(tokenName);
    Mockito.when(token.getPortraitImage()).thenReturn(new MD5Key(tokenImage));

    var result = MessageUtil.getFormattedSay(msg, token, trusted, macroName, macroSource);

    assertEquals(expected, result);
  }

  static List<Arguments> saySource() {
    return List.of(
        // Trusted = false, GM = false
        Arguments.argumentSet(
            "Not trusted, not GM - No HTML",
            "simple",
            "Dragon",
            "87f4e9bfa4f1f3db250b57b3599fa4e9",
            false,
            false,
            "macro name",
            "macro source",
            "<div class='say'><table class='ava-msg'><tr valign='top'><td class='avatar'><img src=\"asset://87f4e9bfa4f1f3db250b57b3599fa4e9-40\" ></td><td class='message'><span class='prefix'>Dragon:</span> simple</td></tr></table></div>"),
        Arguments.argumentSet(
            "Not trusted, not GM - Special characters in message",
            "quote: \"",
            "Elf",
            "c4a499da1e97010b2ff20dcdb4e2054f",
            false,
            false,
            "macro name",
            "macro source",
            "<div class='say'><table class='ava-msg'><tr valign='top'><td class='avatar'><img src=\"asset://c4a499da1e97010b2ff20dcdb4e2054f-40\" ></td><td class='message'><span class='prefix'>Elf:</span> quote: \"</td></tr></table></div>"),
        Arguments.argumentSet(
            "Not trusted, not GM - Nested HTML",
            "</div> Get me out!",
            "Eagle",
            "931c72c41be77a3b317cc6627c959f94",
            false,
            false,
            "macro name",
            "macro source",
            "<div class='say'><table class='ava-msg'><tr valign='top'><td class='avatar'><img src=\"asset://931c72c41be77a3b317cc6627c959f94-40\" ></td><td class='message'><span class='prefix'>Eagle:</span> </div> Get me out!</td></tr></table></div>"),
        Arguments.argumentSet(
            "Not trusted, not GM - Nested HTML in token name",
            "simple",
            "</div> Eagle",
            "931c72c41be77a3b317cc6627c959f94",
            false,
            false,
            "macro name",
            "macro source",
            "<div class='say'><table class='ava-msg'><tr valign='top'><td class='avatar'><img src=\"asset://931c72c41be77a3b317cc6627c959f94-40\" ></td><td class='message'><span class='prefix'>&lt;/div&gt; Eagle:</span> simple</td></tr></table></div>"),
        Arguments.argumentSet(
            "Not trusted, not GM - Nested HTML in macro name",
            "simple",
            "Dragon",
            "87f4e9bfa4f1f3db250b57b3599fa4e9",
            false,
            false,
            "<span style='color:black'>&#9670;</span>",
            "macro source",
            "<div class='say'><table class='ava-msg'><tr valign='top'><td class='avatar'><img src=\"asset://87f4e9bfa4f1f3db250b57b3599fa4e9-40\" ></td><td class='message'><span class='prefix'>Dragon:</span> simple</td></tr></table></div>"),
        Arguments.argumentSet(
            "Not trusted, not GM - Nested HTML in macro source",
            "simple",
            "Dragon",
            "87f4e9bfa4f1f3db250b57b3599fa4e9",
            false,
            false,
            "macro name",
            "<span style='color:black'>&#9670;</span>",
            "<div class='say'><table class='ava-msg'><tr valign='top'><td class='avatar'><img src=\"asset://87f4e9bfa4f1f3db250b57b3599fa4e9-40\" ></td><td class='message'><span class='prefix'>Dragon:</span> simple</td></tr></table></div>"),

        // Trusted = true, GM = false
        Arguments.argumentSet(
            "Trusted, not GM - No HTML",
            "simple",
            "Dragon",
            "87f4e9bfa4f1f3db250b57b3599fa4e9",
            true,
            false,
            "macro name",
            "macro source",
            "<div class='say'><table class='ava-msg'><tr valign='top'><td class='avatar'><img src=\"asset://87f4e9bfa4f1f3db250b57b3599fa4e9-40\" ></td><td class='message'><span class='trusted-prefix' title='macro name@macro source'>Dragon:</span> simple</td></tr></table></div>"),
        Arguments.argumentSet(
            "Trusted, not GM - Special characters in message",
            "quote: \"",
            "Elf",
            "c4a499da1e97010b2ff20dcdb4e2054f",
            true,
            false,
            "macro name",
            "macro source",
            "<div class='say'><table class='ava-msg'><tr valign='top'><td class='avatar'><img src=\"asset://c4a499da1e97010b2ff20dcdb4e2054f-40\" ></td><td class='message'><span class='trusted-prefix' title='macro name@macro source'>Elf:</span> quote: \"</td></tr></table></div>"),
        Arguments.argumentSet(
            "Trusted, not GM - Nested HTML",
            "</div> Get me out!",
            "Eagle",
            "931c72c41be77a3b317cc6627c959f94",
            true,
            false,
            "macro name",
            "macro source",
            "<div class='say'><table class='ava-msg'><tr valign='top'><td class='avatar'><img src=\"asset://931c72c41be77a3b317cc6627c959f94-40\" ></td><td class='message'><span class='trusted-prefix' title='macro name@macro source'>Eagle:</span> </div> Get me out!</td></tr></table></div>"),
        Arguments.argumentSet(
            "Trusted, not GM - Nested HTML in token name",
            "simple",
            "</div> Eagle",
            "931c72c41be77a3b317cc6627c959f94",
            true,
            false,
            "macro name",
            "macro source",
            "<div class='say'><table class='ava-msg'><tr valign='top'><td class='avatar'><img src=\"asset://931c72c41be77a3b317cc6627c959f94-40\" ></td><td class='message'><span class='trusted-prefix' title='macro name@macro source'>&lt;/div&gt; Eagle:</span> simple</td></tr></table></div>"),
        Arguments.argumentSet(
            "Trusted, not GM - Nested HTML in macro name",
            "simple",
            "Dragon",
            "87f4e9bfa4f1f3db250b57b3599fa4e9",
            true,
            false,
            "<span style='color:black'>&#9670;</span>",
            "macro source",
            "<div class='say'><table class='ava-msg'><tr valign='top'><td class='avatar'><img src=\"asset://87f4e9bfa4f1f3db250b57b3599fa4e9-40\" ></td><td class='message'><span class='trusted-prefix' title='&lt;span style=&apos;color:black&apos;&gt;&amp;#9670;&lt;/span&gt;@macro source'>Dragon:</span> simple</td></tr></table></div>"),
        Arguments.argumentSet(
            "Trusted, not GM - Nested HTML in macro source",
            "simple",
            "Dragon",
            "87f4e9bfa4f1f3db250b57b3599fa4e9",
            true,
            false,
            "macro name",
            "<span style='color:black'>&#9670;</span>",
            "<div class='say'><table class='ava-msg'><tr valign='top'><td class='avatar'><img src=\"asset://87f4e9bfa4f1f3db250b57b3599fa4e9-40\" ></td><td class='message'><span class='trusted-prefix' title='macro name@&lt;span style=&apos;color:black&apos;&gt;&amp;#9670;&lt;/span&gt;'>Dragon:</span> simple</td></tr></table></div>"),
        // Trusted = false, GM = true
        Arguments.argumentSet(
            "Not trusted, GM - No HTML",
            "simple",
            "Dragon",
            "87f4e9bfa4f1f3db250b57b3599fa4e9",
            false,
            true,
            "macro name",
            "macro source",
            "<div class='say'><table class='ava-msg'><tr valign='top'><td class='avatar'><img src=\"asset://87f4e9bfa4f1f3db250b57b3599fa4e9-40\" ></td><td class='message'><span class='prefix'>Dragon:</span> simple</td></tr></table></div>"),
        Arguments.argumentSet(
            "Not trusted, GM - Special characters in message",
            "quote: \"",
            "Elf",
            "c4a499da1e97010b2ff20dcdb4e2054f",
            false,
            true,
            "macro name",
            "macro source",
            "<div class='say'><table class='ava-msg'><tr valign='top'><td class='avatar'><img src=\"asset://c4a499da1e97010b2ff20dcdb4e2054f-40\" ></td><td class='message'><span class='prefix'>Elf:</span> quote: \"</td></tr></table></div>"),
        Arguments.argumentSet(
            "Not trusted, GM - Nested HTML",
            "</div> Get me out!",
            "Eagle",
            "931c72c41be77a3b317cc6627c959f94",
            false,
            true,
            "macro name",
            "macro source",
            "<div class='say'><table class='ava-msg'><tr valign='top'><td class='avatar'><img src=\"asset://931c72c41be77a3b317cc6627c959f94-40\" ></td><td class='message'><span class='prefix'>Eagle:</span> </div> Get me out!</td></tr></table></div>"),
        Arguments.argumentSet(
            "Not trusted, GM - Nested HTML in token name",
            "simple",
            "</div> Eagle",
            "931c72c41be77a3b317cc6627c959f94",
            false,
            true,
            "macro name",
            "macro source",
            "<div class='say'><table class='ava-msg'><tr valign='top'><td class='avatar'><img src=\"asset://931c72c41be77a3b317cc6627c959f94-40\" ></td><td class='message'><span class='prefix'>&lt;/div&gt; Eagle:</span> simple</td></tr></table></div>"),
        Arguments.argumentSet(
            "Not trusted, GM - Nested HTML in macro name",
            "simple",
            "Dragon",
            "87f4e9bfa4f1f3db250b57b3599fa4e9",
            false,
            true,
            "<span style='color:black'>&#9670;</span>",
            "macro source",
            "<div class='say'><table class='ava-msg'><tr valign='top'><td class='avatar'><img src=\"asset://87f4e9bfa4f1f3db250b57b3599fa4e9-40\" ></td><td class='message'><span class='prefix'>Dragon:</span> simple</td></tr></table></div>"),
        Arguments.argumentSet(
            "Not trusted, GM - Nested HTML in macro source",
            "simple",
            "Dragon",
            "87f4e9bfa4f1f3db250b57b3599fa4e9",
            false,
            true,
            "macro name",
            "<span style='color:black'>&#9670;</span>",
            "<div class='say'><table class='ava-msg'><tr valign='top'><td class='avatar'><img src=\"asset://87f4e9bfa4f1f3db250b57b3599fa4e9-40\" ></td><td class='message'><span class='prefix'>Dragon:</span> simple</td></tr></table></div>"),
        // Trusted = true, GM = true
        Arguments.argumentSet(
            "Trusted, GM - No HTML",
            "simple",
            "Dragon",
            "87f4e9bfa4f1f3db250b57b3599fa4e9",
            true,
            true,
            "macro name",
            "macro source",
            "<div class='say'><table class='ava-msg'><tr valign='top'><td class='avatar'><img src=\"asset://87f4e9bfa4f1f3db250b57b3599fa4e9-40\" ></td><td class='message'><span class='prefix'>Dragon:</span> simple</td></tr></table></div>"),
        Arguments.argumentSet(
            "Trusted, GM - Special characters in message",
            "quote: \"",
            "Elf",
            "c4a499da1e97010b2ff20dcdb4e2054f",
            true,
            true,
            "macro name",
            "macro source",
            "<div class='say'><table class='ava-msg'><tr valign='top'><td class='avatar'><img src=\"asset://c4a499da1e97010b2ff20dcdb4e2054f-40\" ></td><td class='message'><span class='prefix'>Elf:</span> quote: \"</td></tr></table></div>"),
        Arguments.argumentSet(
            "Trusted, GM - Nested HTML",
            "</div> Get me out!",
            "Eagle",
            "931c72c41be77a3b317cc6627c959f94",
            true,
            true,
            "macro name",
            "macro source",
            "<div class='say'><table class='ava-msg'><tr valign='top'><td class='avatar'><img src=\"asset://931c72c41be77a3b317cc6627c959f94-40\" ></td><td class='message'><span class='prefix'>Eagle:</span> </div> Get me out!</td></tr></table></div>"),
        Arguments.argumentSet(
            "Trusted, GM - Nested HTML in token name",
            "simple",
            "</div> Eagle",
            "931c72c41be77a3b317cc6627c959f94",
            true,
            true,
            "macro name",
            "macro source",
            "<div class='say'><table class='ava-msg'><tr valign='top'><td class='avatar'><img src=\"asset://931c72c41be77a3b317cc6627c959f94-40\" ></td><td class='message'><span class='prefix'>&lt;/div&gt; Eagle:</span> simple</td></tr></table></div>"),
        Arguments.argumentSet(
            "Trusted, GM - Nested HTML in macro name",
            "simple",
            "Dragon",
            "87f4e9bfa4f1f3db250b57b3599fa4e9",
            true,
            true,
            "<span style='color:black'>&#9670;</span>",
            "macro source",
            "<div class='say'><table class='ava-msg'><tr valign='top'><td class='avatar'><img src=\"asset://87f4e9bfa4f1f3db250b57b3599fa4e9-40\" ></td><td class='message'><span class='prefix'>Dragon:</span> simple</td></tr></table></div>"),
        Arguments.argumentSet(
            "Trusted, GM - Nested HTML in macro source",
            "simple",
            "Dragon",
            "87f4e9bfa4f1f3db250b57b3599fa4e9",
            true,
            true,
            "macro name",
            "<span style='color:black'>&#9670;</span>",
            "<div class='say'><table class='ava-msg'><tr valign='top'><td class='avatar'><img src=\"asset://87f4e9bfa4f1f3db250b57b3599fa4e9-40\" ></td><td class='message'><span class='prefix'>Dragon:</span> simple</td></tr></table></div>")
        //
        );
  }

  @ParameterizedTest
  @MethodSource("oocSource")
  void testGetFormattedOoc(String msg, String playerName, String expected) {
    Mockito.when(player.getName()).thenReturn(playerName);

    var result = MessageUtil.getFormattedOoc(msg);

    assertEquals(expected, result);
  }

  static List<Arguments> oocSource() {
    return List.of(
        Arguments.argumentSet(
            "No HTML", "simple", "player", "<div class='ooc'>player: (( simple ))</div>"),
        Arguments.argumentSet(
            "Special characters in message",
            "quote: \"",
            "player",
            "<div class='ooc'>player: (( quote: \" ))</div>"),
        Arguments.argumentSet(
            "Nested HTML",
            "</div> Get me out!",
            "player",
            "<div class='ooc'>player: (( </div> Get me out! ))</div>"),
        Arguments.argumentSet(
            "Nested HTML in player name",
            "simple",
            "</div> player <b>name</b>",
            "<div class='ooc'>&lt;/div&gt; player &lt;b&gt;name&lt;/b&gt;: (( simple ))</div>"));
  }

  @ParameterizedTest
  @MethodSource("selfSource")
  void testGetFormattedSelf(String msg, String expected) {
    var result = MessageUtil.getFormattedSelf(msg);

    assertEquals(expected, result);
  }

  static List<Arguments> selfSource() {
    return List.of(
        Arguments.argumentSet("No HTML", "simple", "<div class='self'>simple</div>"),
        Arguments.argumentSet(
            "Special characters in message", "quote: \"", "<div class='self'>quote: \"</div>"),
        Arguments.argumentSet(
            "Nested HTML", "</div> Get me out!", "<div class='self'></div> Get me out!</div>"));
  }

  @ParameterizedTest
  @MethodSource("systemSource")
  void testGetFormattedSystem(String msg, String expected) {
    var result = MessageUtil.getFormattedSystemMsg(msg);

    assertEquals(expected, result);
  }

  static List<Arguments> systemSource() {
    return List.of(
        Arguments.argumentSet("No HTML", "simple", "<div class='system'>simple</div>"),
        Arguments.argumentSet(
            "Special characters in message", "quote: \"", "<div class='system'>quote: \"</div>"),
        Arguments.argumentSet(
            "Nested HTML", "</div> Get me out!", "<div class='system'></div> Get me out!</div>"));
  }

  @ParameterizedTest
  @MethodSource("toGmSenderSource")
  void testGetFormattedToGmSender(String msg, String expected) {
    var result = MessageUtil.getFormattedToGmSender(msg);

    assertEquals(expected, result);
  }

  static List<Arguments> toGmSenderSource() {
    return List.of(
        Arguments.argumentSet(
            "No HTML", "simple", "<div class='to-gm'>You say to the GMs: simple</div>"),
        Arguments.argumentSet(
            "Special characters in message",
            "quote: \"",
            "<div class='to-gm'>You say to the GMs: quote: \"</div>"),
        Arguments.argumentSet(
            "Nested HTML",
            "</div> Get me out!",
            "<div class='to-gm'>You say to the GMs: </div> Get me out!</div>"));
  }

  @ParameterizedTest
  @MethodSource("toGmRecipientSource")
  void testFormattedToGmRecipient(
      String msg,
      String tokenName,
      boolean trusted,
      boolean isGM,
      String macroName,
      String macroSource,
      String expected) {
    Mockito.when(player.isGM()).thenReturn(isGM);

    var result =
        MessageUtil.getFormattedToGmRecipient(msg, tokenName, trusted, macroName, macroSource);

    assertEquals(expected, result);
  }

  static List<Arguments> toGmRecipientSource() {
    return List.of(
        // Trusted = false, GM = false
        Arguments.argumentSet(
            "Not trusted, not GM - No HTML",
            "simple",
            "Dragon",
            false,
            false,
            "macro name",
            "macro source",
            "<div class='to-gm'><span class='prefix'>Dragon says to the GMs:</span> simple</div>"),
        Arguments.argumentSet(
            "Not trusted, not GM - Special characters in message",
            "quote: \"",
            "Elf",
            false,
            false,
            "macro name",
            "macro source",
            "<div class='to-gm'><span class='prefix'>Elf says to the GMs:</span> quote: \"</div>"),
        Arguments.argumentSet(
            "Not trusted, not GM - Nested HTML",
            "</div> Get me out!",
            "Eagle",
            false,
            false,
            "macro name",
            "macro source",
            "<div class='to-gm'><span class='prefix'>Eagle says to the GMs:</span> </div> Get me out!</div>"),
        Arguments.argumentSet(
            "Not trusted, not GM - Nested HTML in token name",
            "simple",
            "</div> Eagle",
            false,
            false,
            "macro name",
            "macro source",
            "<div class='to-gm'><span class='prefix'>&lt;/div&gt; Eagle says to the GMs:</span> simple</div>"),
        Arguments.argumentSet(
            "Not trusted, not GM - Nested HTML in macro name",
            "simple",
            "Dragon",
            false,
            false,
            "<span style='color:black'>&#9670;</span>",
            "macro source",
            "<div class='to-gm'><span class='prefix'>Dragon says to the GMs:</span> simple</div>"),
        Arguments.argumentSet(
            "Not trusted, not GM - Nested HTML in macro source",
            "simple",
            "Dragon",
            false,
            false,
            "macro name",
            "<span style='color:black'>&#9670;</span>",
            "<div class='to-gm'><span class='prefix'>Dragon says to the GMs:</span> simple</div>"),

        // Trusted = true, GM = false
        Arguments.argumentSet(
            "Trusted, not GM - No HTML",
            "simple",
            "Dragon",
            true,
            false,
            "macro name",
            "macro source",
            "<div class='to-gm'><span class='trusted-prefix' title='macro name@macro source'>Dragon says to the GMs:</span> simple</div>"),
        Arguments.argumentSet(
            "Trusted, not GM - Special characters in message",
            "quote: \"",
            "Elf",
            true,
            false,
            "macro name",
            "macro source",
            "<div class='to-gm'><span class='trusted-prefix' title='macro name@macro source'>Elf says to the GMs:</span> quote: \"</div>"),
        Arguments.argumentSet(
            "Trusted, not GM - Nested HTML",
            "</div> Get me out!",
            "Eagle",
            true,
            false,
            "macro name",
            "macro source",
            "<div class='to-gm'><span class='trusted-prefix' title='macro name@macro source'>Eagle says to the GMs:</span> </div> Get me out!</div>"),
        Arguments.argumentSet(
            "Trusted, not GM - Nested HTML in token name",
            "simple",
            "</div> Eagle",
            true,
            false,
            "macro name",
            "macro source",
            "<div class='to-gm'><span class='trusted-prefix' title='macro name@macro source'>&lt;/div&gt; Eagle says to the GMs:</span> simple</div>"),
        Arguments.argumentSet(
            "Trusted, not GM - Nested HTML in macro name",
            "simple",
            "Dragon",
            true,
            false,
            "<span style='color:black'>&#9670;</span>",
            "macro source",
            "<div class='to-gm'><span class='trusted-prefix' title='&lt;span style=&apos;color:black&apos;&gt;&amp;#9670;&lt;/span&gt;@macro source'>Dragon says to the GMs:</span> simple</div>"),
        Arguments.argumentSet(
            "Trusted, not GM - Nested HTML in macro source",
            "simple",
            "Dragon",
            true,
            false,
            "macro name",
            "<span style='color:black'>&#9670;</span>",
            "<div class='to-gm'><span class='trusted-prefix' title='macro name@&lt;span style=&apos;color:black&apos;&gt;&amp;#9670;&lt;/span&gt;'>Dragon says to the GMs:</span> simple</div>"),
        // Trusted = false, GM = true
        Arguments.argumentSet(
            "Not trusted, GM - No HTML",
            "simple",
            "Dragon",
            false,
            true,
            "macro name",
            "macro source",
            "<div class='to-gm'><span class='prefix'>Dragon says to the GMs:</span> simple</div>"),
        Arguments.argumentSet(
            "Not trusted, GM - Special characters in message",
            "quote: \"",
            "Elf",
            false,
            true,
            "macro name",
            "macro source",
            "<div class='to-gm'><span class='prefix'>Elf says to the GMs:</span> quote: \"</div>"),
        Arguments.argumentSet(
            "Not trusted, GM - Nested HTML",
            "</div> Get me out!",
            "Eagle",
            false,
            true,
            "macro name",
            "macro source",
            "<div class='to-gm'><span class='prefix'>Eagle says to the GMs:</span> </div> Get me out!</div>"),
        Arguments.argumentSet(
            "Not trusted, GM - Nested HTML in token name",
            "simple",
            "</div> Eagle",
            false,
            true,
            "macro name",
            "macro source",
            "<div class='to-gm'><span class='prefix'>&lt;/div&gt; Eagle says to the GMs:</span> simple</div>"),
        Arguments.argumentSet(
            "Not trusted, GM - Nested HTML in macro name",
            "simple",
            "Dragon",
            false,
            true,
            "<span style='color:black'>&#9670;</span>",
            "macro source",
            "<div class='to-gm'><span class='prefix'>Dragon says to the GMs:</span> simple</div>"),
        Arguments.argumentSet(
            "Not trusted, GM - Nested HTML in macro source",
            "simple",
            "Dragon",
            false,
            true,
            "macro name",
            "<span style='color:black'>&#9670;</span>",
            "<div class='to-gm'><span class='prefix'>Dragon says to the GMs:</span> simple</div>"),
        // Trusted = true, GM = true
        Arguments.argumentSet(
            "Trusted, GM - No HTML",
            "simple",
            "Dragon",
            true,
            true,
            "macro name",
            "macro source",
            "<div class='to-gm'><span class='prefix'>Dragon says to the GMs:</span> simple</div>"),
        Arguments.argumentSet(
            "Trusted, GM - Special characters in message",
            "quote: \"",
            "Elf",
            true,
            true,
            "macro name",
            "macro source",
            "<div class='to-gm'><span class='prefix'>Elf says to the GMs:</span> quote: \"</div>"),
        Arguments.argumentSet(
            "Trusted, GM - Nested HTML",
            "</div> Get me out!",
            "Eagle",
            true,
            true,
            "macro name",
            "macro source",
            "<div class='to-gm'><span class='prefix'>Eagle says to the GMs:</span> </div> Get me out!</div>"),
        Arguments.argumentSet(
            "Trusted, GM - Nested HTML in token name",
            "simple",
            "</div> Eagle",
            true,
            true,
            "macro name",
            "macro source",
            "<div class='to-gm'><span class='prefix'>&lt;/div&gt; Eagle says to the GMs:</span> simple</div>"),
        Arguments.argumentSet(
            "Trusted, GM - Nested HTML in macro name",
            "simple",
            "Dragon",
            true,
            true,
            "<span style='color:black'>&#9670;</span>",
            "macro source",
            "<div class='to-gm'><span class='prefix'>Dragon says to the GMs:</span> simple</div>"),
        Arguments.argumentSet(
            "Trusted, GM - Nested HTML in macro source",
            "simple",
            "Dragon",
            true,
            true,
            "macro name",
            "<span style='color:black'>&#9670;</span>",
            "<div class='to-gm'><span class='prefix'>Dragon says to the GMs:</span> simple</div>")
        //
        );
  }

  @ParameterizedTest
  @MethodSource("whisperRecipientSource")
  void testGetFormattedWhisperRecipient(String msg, String sender, String expected) {
    var result = MessageUtil.getFormattedWhisperRecipient(msg, sender);

    assertEquals(expected, result);
  }

  static List<Arguments> whisperRecipientSource() {
    return List.of(
        Arguments.argumentSet(
            "No HTML", "simple", "sender", "<div class='whisper'>sender whispers: simple</div>"),
        Arguments.argumentSet(
            "Special characters in message",
            "quote: \"",
            "sender",
            "<div class='whisper'>sender whispers: quote: \"</div>"),
        Arguments.argumentSet(
            "Nested HTML",
            "</div> Get me out!",
            "sender",
            "<div class='whisper'>sender whispers: </div> Get me out!</div>"),
        Arguments.argumentSet(
            "Nested HTML in sender",
            "simple",
            "</div> sender",
            "<div class='whisper'>&lt;/div&gt; sender whispers: simple</div>"));
  }

  @ParameterizedTest
  @MethodSource("whisperSenderSource")
  void testGetFormattedWhisperSender(String msg, String recipients, String expected) {
    var result = MessageUtil.getFormattedWhisperSender(msg, recipients);

    assertEquals(expected, result);
  }

  static List<Arguments> whisperSenderSource() {
    return List.of(
        Arguments.argumentSet(
            "No HTML",
            "simple",
            "recipient",
            "<div class='whisper'>You whisper to recipient: simple</div>"),
        Arguments.argumentSet(
            "Special characters in message",
            "quote: \"",
            "recipient",
            "<div class='whisper'>You whisper to recipient: quote: \"</div>"),
        Arguments.argumentSet(
            "Nested HTML",
            "</div> Get me out!",
            "recipient",
            "<div class='whisper'>You whisper to recipient: </div> Get me out!</div>"),
        Arguments.argumentSet(
            "Nested HTML in recipients",
            "simple",
            "</div> recipient",
            "<div class='whisper'>You whisper to &lt;/div&gt; recipient: simple</div>"));
  }
}
