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
package net.rptools.maptool.test.protocol.lib;

import java.net.URL;
import java.net.URLConnection;
import java.net.URLStreamHandler;

/**
 * Lets tests build {@code lib://} URLs. MapTool installs its own handler for the protocol at
 * startup, but a URL stream handler factory can only be installed once per JVM. Setting the {@code
 * java.protocol.handler.pkgs} system property to {@code net.rptools.maptool.test.protocol} finds
 * this class instead. It never opens a connection, as add-on libraries read their files themselves.
 */
public class Handler extends URLStreamHandler {
  @Override
  protected URLConnection openConnection(URL u) {
    throw new UnsupportedOperationException("Tests do not open lib:// connections");
  }
}
