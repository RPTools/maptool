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
package net.rptools.maptool.client;

import static org.junit.jupiter.api.Assertions.assertEquals;

import net.rptools.maptool.client.MapToolRegistry.RegisterResponse;
import net.rptools.maptool.client.MapToolRegistry.Registration;
import org.junit.jupiter.api.Test;

/** Reading the server registry's replies to a registration, as the registry sends them. */
class MapToolRegistryTest {

  @Test
  void aNewRegistrationGetsItsIdFromServerId() {
    assertEquals(
        new Registration(RegisterResponse.OK, "new-id"),
        MapToolRegistry.readRegistration(
            "{\"status\": \"ok\", \"serverId\": \"new-id\", \"heartBeatMinutes\": 10}"));
  }

  @Test
  void aServerRegisteringAgainUnderItsOwnNameGetsItsExistingIdFromId() {
    assertEquals(
        new Registration(RegisterResponse.OK, "existing-id"),
        MapToolRegistry.readRegistration(
            "{\"status\": \"ok\", \"id\": \"existing-id\", \"heartBeatMinutes\": 10}"));
  }

  @Test
  void aNameHeldByAnotherServerIsReportedAsSuch() {
    assertEquals(
        new Registration(RegisterResponse.NAME_EXISTS, null),
        MapToolRegistry.readRegistration("{\"status\": \"name-exists\"}"));
  }

  @Test
  void anOkWithoutAnIdIsAnError() {
    assertEquals(
        new Registration(RegisterResponse.ERROR, null),
        MapToolRegistry.readRegistration("{\"status\": \"ok\"}"));
  }

  @Test
  void aReplyThatIsNotJsonIsAnError() {
    assertEquals(
        new Registration(RegisterResponse.ERROR, null),
        MapToolRegistry.readRegistration("Bad Request"));
  }
}
