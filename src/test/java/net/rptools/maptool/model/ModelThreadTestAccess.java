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

/** Lets tests outside this package switch the model thread back to the EDT. */
public final class ModelThreadTestAccess {
  private ModelThreadTestAccess() {}

  /** See {@link ModelThread#useEventDispatchThread()}. */
  public static void useEventDispatchThread() throws InterruptedException {
    ModelThread.useEventDispatchThread();
  }
}
