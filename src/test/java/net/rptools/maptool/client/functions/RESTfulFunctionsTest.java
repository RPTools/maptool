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
package net.rptools.maptool.client.functions;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.sun.net.httpserver.HttpServer;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import org.junit.jupiter.api.Test;

class RESTfulFunctionsTest {

  /** A response without a Content-Type header (e.g. 204 No Content) must not throw. */
  @Test
  void responseWithoutContentTypeIsHandled() throws Exception {
    var server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    server.createContext(
        "/",
        exchange -> {
          exchange.sendResponseHeaders(204, -1);
          exchange.close();
        });
    server.start();
    try {
      var field = RESTfulFunctions.class.getDeclaredField("client");
      field.setAccessible(true);
      var client = (OkHttpClient) field.get(RESTfulFunctions.getInstance());
      var request =
          new Request.Builder()
              .url("http://127.0.0.1:" + server.getAddress().getPort() + "/")
              .post(okhttp3.RequestBody.create(null, "{}"))
              .build();
      try (Response response = client.newCall(request).execute()) {
        assertEquals(204, response.code());
      }
    } finally {
      server.stop(0);
    }
  }
}
