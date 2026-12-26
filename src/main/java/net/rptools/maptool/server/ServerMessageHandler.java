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
package net.rptools.maptool.server;

import static net.rptools.maptool.server.proto.Message.MessageTypeCase.HEARTBEAT_MSG;

import java.awt.geom.Area;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import net.rptools.clientserver.simple.MessageHandler;
import net.rptools.lib.MD5Key;
import net.rptools.maptool.client.ClientMessageHandler;
import net.rptools.maptool.client.MapTool;
import net.rptools.maptool.client.ServerCommandClientImpl;
import net.rptools.maptool.common.MapToolConstants;
import net.rptools.maptool.events.MapToolEventBus;
import net.rptools.maptool.model.*;
import net.rptools.maptool.model.InitiativeList.TokenInitiative;
import net.rptools.maptool.model.Zone.VisionType;
import net.rptools.maptool.model.drawing.Drawable;
import net.rptools.maptool.model.drawing.DrawnElement;
import net.rptools.maptool.model.drawing.Pen;
import net.rptools.maptool.model.topology.Wall;
import net.rptools.maptool.model.topology.WallTopology;
import net.rptools.maptool.model.zones.TokensAdded;
import net.rptools.maptool.model.zones.TokensRemoved;
import net.rptools.maptool.model.zones.ZoneAdded;
import net.rptools.maptool.model.zones.ZoneRemoved;
import net.rptools.maptool.server.proto.*;
import net.rptools.maptool.transfer.AssetProducer;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * This class is used by the server host to receive client commands sent through {@link
 * ServerCommandClientImpl ServerCommandClientImpl}. Once the command is received, this will update
 * the server data, before forwarding the command to the clients. Clients will then handle the
 * command through {@link ClientMessageHandler ClientMethodHandler}. Updating the server itself is
 * important as new client receive the server's campaign data when connecting.
 *
 * @author drice *
 */
public class ServerMessageHandler implements MessageHandler {
  private final MapToolServer server;
  private static final Logger log = LogManager.getLogger(ServerMessageHandler.class);

  public ServerMessageHandler(MapToolServer server) {
    this.server = server;
  }

  @Override
  public void handleMessage(String id, byte[] message) {
    try {
      var msg = Message.parseFrom(message);
      var msgType = msg.getMessageTypeCase();

      log.debug("from " + id + " got: " + msgType);

      // We don't do anything with heartbeats they are only there to avoid routers dropping the
      // connection. So just ignore then.
      if (msgType == HEARTBEAT_MSG) {
        return;
      }

      switch (msgType) {
        case UPDATE_MASK_TOPOLOGY_MSG -> {
          handle(msg.getUpdateMaskTopologyMsg());
          sendToClients(id, msg);
        }
        case BRING_TOKENS_TO_FRONT_MSG -> handle(msg.getBringTokensToFrontMsg());
        case BOOT_PLAYER_MSG -> {
          handle(msg.getBootPlayerMsg());
          sendToClients(id, msg);
        }
        case CHANGE_ZONE_DISPLAY_NAME_MSG -> handle(msg.getChangeZoneDisplayNameMsg(), msg);
        case CLEAR_ALL_DRAWINGS_MSG -> {
          handle(msg.getClearAllDrawingsMsg());
          sendToAllClients(msg);
        }
        case CLEAR_EXPOSED_AREA_MSG -> {
          handle(msg.getClearExposedAreaMsg());
          sendToClients(id, msg);
        }
        case DRAW_MSG -> {
          sendToAllClients(msg);
          handle(msg.getDrawMsg());
        }
        case EDIT_TOKEN_MSG -> {
          handle(id, msg.getEditTokenMsg());
          sendToClients(id, msg);
        }
        case ENFORCE_NOTIFICATION_MSG,
                ENFORCE_ZONE_MSG,
                ENFORCE_ZONE_VIEW_MSG,
                EXEC_LINK_MSG,
                EXEC_FUNCTION_MSG,
                MESSAGE_MSG,
                RESTORE_ZONE_VIEW_MSG,
                SET_LIVE_TYPING_LABEL_MSG,
                START_TOKEN_MOVE_MSG,
                STOP_TOKEN_MOVE_MSG,
                TOGGLE_TOKEN_MOVE_WAYPOINT_MSG,
                UPDATE_TOKEN_MOVE_MSG ->
            sendToClients(id, msg);
        // Add-ons are stored in the server's own list straight away, not on the model thread, for
        // the same reasons as game data. They are not registered: the server never runs them.
        case ADD_ADD_ON_LIBRARY_MSG -> {
          server.getAddOnLibraries().add(msg.getAddAddOnLibraryMsg().getAddOnsList());
          sendToClients(id, msg);
        }
        case REMOVE_ADD_ON_LIBRARY_MSG -> {
          server.getAddOnLibraries().remove(msg.getRemoveAddOnLibraryMsg().getNamespacesList());
          sendToClients(id, msg);
        }
        case REMOVE_ALL_ADD_ON_LIBRARIES_MSG -> {
          server.getAddOnLibraries().clear();
          sendToClients(id, msg);
        }
        // Game data is applied to the server's own copy straight away, not on the model thread:
        // it is not part of the campaign, and a player joining next must get it.
        case UPDATE_DATA_STORE_MSG -> {
          server.getGameData().add(msg.getUpdateDataStoreMsg().getStore());
          sendToClients(id, msg);
        }
        case UPDATE_DATA_NAMESPACE_MSG -> {
          server.getGameData().add(msg.getUpdateDataNamespaceMsg().getData());
          sendToClients(id, msg);
        }
        case UPDATE_DATA_MSG -> {
          var dataMsg = msg.getUpdateDataMsg();
          server.getGameData().set(dataMsg.getType(), dataMsg.getNamespace(), dataMsg.getValue());
          sendToClients(id, msg);
        }
        case REMOVE_DATA_MSG -> {
          var dataMsg = msg.getRemoveDataMsg();
          server.getGameData().remove(dataMsg.getType(), dataMsg.getNamespace(), dataMsg.getName());
          sendToClients(id, msg);
        }
        case REMOVE_DATA_STORE_MSG -> {
          server.getGameData().clear();
          sendToClients(id, msg);
        }
        case SET_BOARD_MSG -> {
          handle(msg.getSetBoardMsg());
          sendToClients(id, msg);
        }
        case EXPOSE_FOW_MSG -> {
          handle(msg.getExposeFowMsg());
          sendToClients(id, msg);
        }
        case GET_ASSET_MSG -> handle(id, msg.getGetAssetMsg());
        case GET_ZONE_MSG -> handle(id, msg.getGetZoneMsg());
        case HEARTBEAT_MSG -> {
          /* nothing yet */
        }
        case HIDE_FOW_MSG -> {
          handle(msg.getHideFowMsg());
          sendToAllClients(msg);
        }
        case HIDE_POINTER_MSG, MOVE_POINTER_MSG, SHOW_POINTER_MSG -> sendToAllClients(msg);
        case PUT_ASSET_MSG -> handle(msg.getPutAssetMsg());
        case PUT_LABEL_MSG -> {
          handle(msg.getPutLabelMsg());
          sendToClients(id, msg);
        }
        case PUT_TOKEN_MSG -> {
          handle(id, msg.getPutTokenMsg());
          sendToClients(id, msg);
        }
        case PUT_ZONE_MSG -> {
          handle(msg.getPutZoneMsg());
          sendToClients(id, msg);
        }
        case REMOVE_ASSET_MSG -> handle(msg.getRemoveAssetMsg());
        case REMOVE_LABEL_MSG -> {
          handle(msg.getRemoveLabelMsg());
          sendToAllClients(msg);
        }
        case REMOVE_TOKENS_MSG -> {
          handle(msg.getRemoveTokensMsg());
          sendToClients(id, msg);
        }
        case REMOVE_ZONE_MSG -> {
          handle(msg.getRemoveZoneMsg());
          sendToClients(id, msg);
        }
        case RENAME_ZONE_MSG -> {
          handle(msg.getRenameZoneMsg());
          sendToAllClients(msg);
        }
        case SEND_TOKENS_TO_BACK_MSG -> handle(msg.getSendTokensToBackMsg());
        case SET_CAMPAIGN_MSG -> {
          handle(msg.getSetCampaignMsg());
          sendToClients(id, msg);
        }
        case SET_CAMPAIGN_NAME_MSG -> {
          handle(msg.getSetCampaignNameMsg());
          sendToClients(id, msg);
        }
        case SET_CAMPAIGN_LANDING_MAP_MSG -> {
          handle(msg.getSetCampaignLandingMapMsg());
          sendToClients(id, msg);
        }
        case SET_FOW_MSG -> {
          handle(msg.getSetFowMsg());
          sendToAllClients(msg);
        }
        case SET_VISION_TYPE_MSG -> {
          handle(msg.getSetVisionTypeMsg());
          sendToAllClients(msg);
        }
        case SET_ZONE_GRID_SIZE_MSG -> {
          handle(msg.getSetZoneGridSizeMsg());
          sendToAllClients(msg);
        }
        case SET_ZONE_HAS_FOW_MSG -> {
          handle(msg.getSetZoneHasFowMsg());
          sendToAllClients(msg);
        }
        case UPDATE_DRAWING_MSG -> {
          handle(msg.getUpdateDrawingMsg());
          sendToAllClients(msg);
        }
        case UPDATE_TOKEN_PROPERTY_MSG -> {
          handle(msg.getUpdateTokenPropertyMsg());
          sendToClients(id, msg);
        }
        case SET_ZONE_VISIBILITY_MSG -> {
          handle(msg.getSetZoneVisibilityMsg());
          sendToAllClients(msg);
        }
        case UNDO_DRAW_MSG -> {
          sendToAllClients(msg);
          handle(msg.getUndoDrawMsg());
        }
        case SET_SERVER_POLICY_MSG -> {
          handle(msg.getSetServerPolicyMsg());
          sendToClients(id, msg);
        }
        case UPDATE_CAMPAIGN_MSG -> {
          handle(msg.getUpdateCampaignMsg());
          sendToClients(id, msg);
        }
        case UPDATE_INITIATIVE_MSG -> {
          handle(msg.getUpdateInitiativeMsg());
          sendToAllClients(msg);
        }
        case UPDATE_TOKEN_INITIATIVE_MSG -> {
          handle(msg.getUpdateTokenInitiativeMsg());
          sendToAllClients(msg);
        }
        case UPDATE_CAMPAIGN_MACROS_MSG -> {
          handle(msg.getUpdateCampaignMacrosMsg());
          sendToClients(id, msg);
        }
        case UPDATE_GM_MACROS_MSG -> {
          handle(msg.getUpdateGmMacrosMsg());
          sendToClients(id, msg);
        }
        case UPDATE_EXPOSED_AREA_META_MSG -> {
          handle(msg.getUpdateExposedAreaMetaMsg());
          sendToClients(id, msg);
        }
        case UPDATE_PLAYER_STATUS_MSG -> {
          handle(id, msg.getUpdatePlayerStatusMsg());
          sendToClients(id, msg);
        }
        case SET_WALL_TOPOLOGY_MSG -> {
          handle(msg.getSetWallTopologyMsg());
          sendToClients(id, msg);
        }
        case UPDATE_WALL_DATA_MSG -> {
          handle(msg.getUpdateWallDataMsg());
          sendToClients(id, msg);
        }
        case UPDATE_LOOKUP_TABLE_MSG -> {
          handle(msg.getUpdateLookupTableMsg());
          sendToClients(id, msg);
        }
        case DELETE_LOOKUP_TABLE_MSG -> {
          handle(msg.getDeleteLookupTableMsg());
          sendToClients(id, msg);
        }
        case SET_SHOW_COORDINATES_MSG -> {
          handle(msg.getSetShowCoordinatesMsg());
          sendToClients(id, msg);
        }
        default -> log.warn(msgType + " not handled.");
      }
      log.debug("from " + id + " handled: " + msgType);
    } catch (Exception e) {
      MapTool.showError("Unexpected error during message handling", e);
    }
  }

  private void handle(UpdateExposedAreaMetaMsg msg) {
    ModelThread.invokeLater(
        () -> {
          var zoneGUID = GUID.valueOf(msg.getZoneGuid());

          Zone zone = server.getCampaign().getZone(zoneGUID);
          if (zone == null) {
            return;
          }

          zone.setExposedAreaMetaData(
              msg.hasTokenGuid() ? GUID.valueOf(msg.getTokenGuid().getValue()) : null,
              new ExposedAreaMetaData(Mapper.map(msg.getArea()))); // update the server
        });
  }

  private void handle(UpdateGmMacrosMsg msg) {
    ModelThread.invokeLater(
        () -> {
          var campaignMacros =
              msg.getMacrosList().stream()
                  .map(MacroButtonProperties::fromDto)
                  .collect(Collectors.toList());
          server.getCampaign().setGmMacroButtonPropertiesArray(campaignMacros);
        });
  }

  private void handle(UpdateCampaignMacrosMsg msg) {
    ModelThread.invokeLater(
        () -> {
          var campaignMacros =
              msg.getMacrosList().stream()
                  .map(MacroButtonProperties::fromDto)
                  .collect(Collectors.toList());
          server.getCampaign().setMacroButtonPropertiesArray(campaignMacros);
        });
  }

  private void handle(UpdateTokenInitiativeMsg msg) {
    ModelThread.invokeLater(
        () -> {
          var zoneGUID = GUID.valueOf(msg.getZoneGuid());
          var tokenId = GUID.valueOf(msg.getTokenGuid());
          var index = msg.getIndex();
          var isHolding = msg.getIsHolding();
          var state = msg.hasState() ? msg.getState().getValue() : null;

          Zone zone = server.getCampaign().getZone(zoneGUID);
          if (zone == null) {
            return;
          }

          InitiativeList list = zone.getInitiativeList();
          TokenInitiative ti = list.getTokenInitiative(index);
          if (!ti.getId().equals(tokenId)) {
            // Index doesn't point to same token, try to find it
            Token token = zone.getToken(tokenId);
            List<Integer> tokenIndex = list.indexOf(token);

            // If token in list more than one time, punt
            if (tokenIndex.size() != 1) return;
            ti = list.getTokenInitiative(tokenIndex.get(0));
          } // endif
          ti.update(isHolding, state);
        });
  }

  private void handle(UpdateInitiativeMsg msg) {
    ModelThread.invokeLater(
        () -> {
          if (msg.hasList()) {
            var list = InitiativeList.fromDto(msg.getList());
            if (list.getZone() == null) {
              return;
            }
            Zone zone = server.getCampaign().getZone(list.getZone().getId());
            if (zone != null) {
              zone.setInitiativeList(list);
            }
          }
        });
  }

  private void handle(UpdateCampaignMsg msg) {
    ModelThread.invokeLater(
        () -> {
          server
              .getCampaign()
              .replaceCampaignProperties(CampaignProperties.fromDto(msg.getProperties()));
        });
  }

  private void handle(SetServerPolicyMsg msg) {
    ModelThread.invokeLater(
        () -> {
          server.updateServerPolicy(
              ServerPolicy.fromDto(msg.getPolicy())); // updates the server policy, fixes #1648
        });
  }

  private void handle(UndoDrawMsg msg) {
    // This is a problem. The contents of the UndoManager are not synchronized across machines
    // so if one machine uses Meta-Z to undo a drawing, that drawable will be removed on all
    // machines, but there is no attempt to keep the UndoManager in sync. So that same drawable
    // will still be in the UndoManager queue on other machines. Ideally we should be filtering
    // the local Undomanager queue based on the drawable (removing it when we find it), but
    // the Swing UndoManager doesn't provide that capability so we would need to subclass it.
    // And if we're going to do that, we may as well fix the other problems: the UndoManager should
    // be per-map and per-layer (?) and not a singleton instance for the entire application! But
    // now we're talking a pretty intrusive set of changes: when a zone is deleted, the UndoManagers
    // would need to be cleared and duplicating a zone means doing a deep copy on the UndoManager
    // or flushing it entirely in the new zone. We'll save all of this for a separate patch against
    // 1.3 or
    // for 1.4.
    ModelThread.invokeLater(
        () -> {
          var zoneGUID = GUID.valueOf(msg.getZoneGuid());
          var drawableGuid = GUID.valueOf(msg.getDrawableGuid());

          Zone zone = server.getCampaign().getZone(zoneGUID);
          if (zone == null) {
            return;
          }

          zone.removeDrawable(drawableGuid);
        });
  }

  private void handle(SetZoneVisibilityMsg msg) {
    ModelThread.invokeLater(
        () -> {
          var zoneGUID = GUID.valueOf(msg.getZoneGuid());
          var isVisible = msg.getIsVisible();

          var zone = server.getCampaign().getZone(zoneGUID);
          if (zone != null) {
            zone.setVisible(isVisible);
          }
        });
  }

  private void handle(UpdateTokenMsg msg) {
    ModelThread.invokeLater(
        () -> {
          var zoneGUID = GUID.fromDto(msg.getZoneGuid());
          var tokenGUID = GUID.fromDto(msg.getTokenGuid());
          var updates = msg.getUpdateList();

          var zone = server.getCampaign().getZone(zoneGUID);
          if (zone == null) {
            // Nothing to apply it to.
            return;
          }

          var token = zone.getToken(tokenGUID);
          if (token == null) {
            // Nothing to apply it to.
            return;
          }

          token.updateProperties(updates);
        });
  }

  private void handle(UpdateDrawingMsg msg) {
    ModelThread.invokeLater(
        () -> {
          var zoneGUID = GUID.valueOf(msg.getZoneGuid());
          var drawing = DrawnElement.fromDto(msg.getDrawing());
          var pen = Pen.fromDto(msg.getPen());

          Zone zone = server.getCampaign().getZone(zoneGUID);
          if (zone == null) {
            return;
          }

          zone.updateDrawable(drawing, pen);
        });
  }

  private void handle(SetZoneHasFowMsg msg) {
    ModelThread.invokeLater(
        () -> {
          var zoneGUID = GUID.valueOf(msg.getZoneGuid());
          var hasFow = msg.getHasFow();

          Zone zone = server.getCampaign().getZone(zoneGUID);
          if (zone == null) {
            return;
          }

          zone.setHasFog(hasFow);
        });
  }

  private void handle(SetZoneGridSizeMsg msg) {
    ModelThread.invokeLater(
        () -> {
          var zoneGUID = GUID.valueOf(msg.getZoneGuid());
          var size = msg.getSize();
          var xOffset = msg.getXOffset();
          var yOffset = msg.getYOffset();
          var color = msg.getColor();

          Zone zone = server.getCampaign().getZone(zoneGUID);
          if (zone == null) {
            return;
          }

          Grid grid = zone.getGrid();
          grid.setSize(size);
          grid.setOffset(xOffset, yOffset);
          zone.setGridColor(color);
        });
  }

  private void handle(SetVisionTypeMsg msg) {
    ModelThread.invokeLater(
        () -> {
          var zoneGUID = GUID.valueOf(msg.getZoneGuid());
          var visionType = VisionType.valueOf(msg.getVision().name());

          Zone zone = server.getCampaign().getZone(zoneGUID);
          if (zone == null) {
            return;
          }

          zone.setVisionType(visionType);
        });
  }

  private void handle(SetFowMsg msg) {
    ModelThread.invokeLater(
        () -> {
          var zoneGUID = GUID.valueOf(msg.getZoneGuid());
          var area = Mapper.map(msg.getArea());
          var selectedTokens =
              msg.getSelectedTokensList().stream().map(GUID::valueOf).collect(Collectors.toSet());

          Zone zone = server.getCampaign().getZone(zoneGUID);
          if (zone == null) {
            return;
          }

          zone.setFogArea(area, selectedTokens);
        });
  }

  private void handle(SetCampaignNameMsg msg) {
    ModelThread.invokeLater(
        () -> {
          server.getCampaign().setName(msg.getName());
        });
  }

  private void handle(SetCampaignLandingMapMsg msg) {
    ModelThread.invokeLater(
        () -> {
          if (msg.hasLandingMapId()) {
            server.getCampaign().setLandingMapId(GUID.valueOf(msg.getLandingMapId()));
          } else {
            server.getCampaign().setLandingMapId(null);
          }
        });
  }

  private void handle(SetCampaignMsg msg) {
    ModelThread.invokeLater(
        () -> {
          server.setCampaign(Campaign.fromDto(msg.getCampaign()));
        });
  }

  private void handle(SendTokensToBackMsg msg) {
    ModelThread.invokeLater(
        () -> {
          var zoneGUID = GUID.valueOf(msg.getZoneGuid());
          var tokens =
              msg.getTokenGuidsList().stream().map(GUID::valueOf).collect(Collectors.toSet());

          Zone zone = server.getCampaign().getZone(zoneGUID);
          if (zone == null) {
            return;
          }

          // Get the tokens to update
          List<Token> tokenList = new ArrayList<>();
          for (GUID tokenGUID : tokens) {
            Token token = zone.getToken(tokenGUID);
            if (token != null) {
              tokenList.add(token);
            }
          }
          // Arrange
          tokenList.sort(Zone.TOKEN_Z_ORDER_COMPARATOR);

          // Update
          int z = zone.getSmallestZOrder() - 1;
          for (Token token : tokenList) {
            token.setZOrder(z--);
          }
          // Broadcast
          for (Token token : tokenList) {
            var putTokenMsg =
                PutTokenMsg.newBuilder().setZoneGuid(zoneGUID.toString()).setToken(token.toDto());
            sendToAllClients(Message.newBuilder().setPutTokenMsg(putTokenMsg).build());
          }
          zone.sortZOrder(); // update new ZOrder on server zone
        });
  }

  private void handle(RenameZoneMsg msg) {
    ModelThread.invokeLater(
        () -> {
          var zoneGUID = GUID.valueOf(msg.getZoneGuid());
          var name = msg.getName();

          Zone zone = server.getCampaign().getZone(zoneGUID);
          if (zone == null) {
            return;
          }

          zone.setName(name);
        });
  }

  private void handle(RemoveZoneMsg msg) {
    ModelThread.invokeLater(
        () -> {
          var zoneGUID = GUID.valueOf(msg.getZoneGuid());

          var zone = server.getCampaign().removeZone(zoneGUID);
          if (zone == null) {
            return;
          }

          // Now we have fire off adding the tokens in the zone
          new MapToolEventBus()
              .getMainEventBus()
              .post(new TokensRemoved(zone, zone.getAllTokens()));
          new MapToolEventBus().getMainEventBus().post(new ZoneRemoved(zone));
        });
  }

  private void handle(RemoveTokensMsg msg) {
    ModelThread.invokeLater(
        () -> {
          var zoneGUID = GUID.valueOf(msg.getZoneGuid());
          var tokenGUIDs =
              msg.getTokenGuidList().stream().map(GUID::valueOf).collect(Collectors.toList());

          Zone zone = server.getCampaign().getZone(zoneGUID);
          if (zone == null) {
            return;
          }

          zone.removeTokens(tokenGUIDs); // remove server tokens
        });
  }

  private void handle(RemoveLabelMsg msg) {
    ModelThread.invokeLater(
        () -> {
          var zoneGUID = GUID.valueOf(msg.getZoneGuid());
          var labelGUID = GUID.valueOf(msg.getLabelGuid());

          var zone = server.getCampaign().getZone(zoneGUID);
          if (zone == null) {
            return;
          }

          zone.removeLabel(labelGUID);
        });
  }

  private void handle(RemoveAssetMsg msg) {
    AssetManager.removeAsset(new MD5Key(msg.getAssetId()));
  }

  private void handle(PutZoneMsg msg) {
    ModelThread.invokeLater(
        () -> {
          final var zone = Zone.fromDto(msg.getZone());
          server.getCampaign().putZone(zone);

          // Now we have fire off adding the tokens in the zone
          new MapToolEventBus().getMainEventBus().post(new ZoneAdded(zone));
          new MapToolEventBus().getMainEventBus().post(new TokensAdded(zone, zone.getAllTokens()));
        });
  }

  private void handle(PutLabelMsg msg) {
    ModelThread.invokeLater(
        () -> {
          var zoneGUID = GUID.valueOf(msg.getZoneGuid());

          Zone zone = server.getCampaign().getZone(zoneGUID);
          if (zone == null) {
            return;
          }

          zone.putLabel(Label.fromDto(msg.getLabel()));
        });
  }

  private void handle(PutAssetMsg msg) {
    ModelThread.invokeLater(
        () -> {
          AssetManager.putAsset(Asset.fromDto(msg.getAsset()));
        });
  }

  private void handle(HideFowMsg msg) {
    ModelThread.invokeLater(
        () -> {
          var zoneGUID = GUID.valueOf(msg.getZoneGuid());
          var area = Mapper.map(msg.getArea());
          var selectedTokens =
              msg.getTokenGuidList().stream().map(GUID::valueOf).collect(Collectors.toSet());

          Zone zone = server.getCampaign().getZone(zoneGUID);
          if (zone == null) {
            return;
          }

          zone.hideArea(area, selectedTokens);
        });
  }

  private void handle(String id, GetZoneMsg msg) {
    ModelThread.invokeLater(
        () -> {
          var zoneGUID = GUID.valueOf(msg.getZoneGuid());

          var zone = server.getCampaign().getZone(zoneGUID);
          if (zone == null) {
            return;
          }

          var putZoneMsg = PutZoneMsg.newBuilder().setZone(zone.toDto());
          server.sendMessage(id, Message.newBuilder().setPutZoneMsg(putZoneMsg).build());
        });
  }

  private void handle(String id, GetAssetMsg msg) {
    getAsset(id, new MD5Key(msg.getAssetId()));
  }

  private void handle(ExposeFowMsg msg) {
    ModelThread.invokeLater(
        () -> {
          var zoneGUID = GUID.valueOf(msg.getZoneGuid());
          Area area = Mapper.map(msg.getArea());
          var selectedTokens =
              msg.getTokenGuidList().stream().map(GUID::valueOf).collect(Collectors.toSet());

          Zone zone = server.getCampaign().getZone(zoneGUID);
          if (zone == null) {
            return;
          }

          zone.exposeArea(area, selectedTokens);
        });
  }

  private void handle(String clientId, PutTokenMsg putTokenMsg) {
    ModelThread.invokeLater(
        () -> {
          var zoneGUID = GUID.valueOf(putTokenMsg.getZoneGuid());
          var token = Token.fromDto(putTokenMsg.getToken());
          putToken(clientId, zoneGUID, token);
        });
  }

  private void handle(String clientId, EditTokenMsg editTokenMsg) {
    ModelThread.invokeLater(
        () -> {
          var zoneGUID = GUID.valueOf(editTokenMsg.getZoneGuid());
          var token = Token.fromDto(editTokenMsg.getToken());
          putToken(clientId, zoneGUID, token);
        });
  }

  private void handle(DrawMsg drawMsg) {
    ModelThread.invokeLater(
        () -> {
          var zoneGUID = GUID.valueOf(drawMsg.getZoneGuid());
          var pen = Pen.fromDto(drawMsg.getPen());
          var drawable = Drawable.fromDto(drawMsg.getDrawable());

          Zone zone = server.getCampaign().getZone(zoneGUID);
          if (zone == null) {
            return;
          }

          zone.addDrawable(new DrawnElement(drawable, pen));
        });
  }

  private void handle(ClearExposedAreaMsg clearExposedAreaMsg) {
    ModelThread.invokeLater(
        () -> {
          var zoneGUID = GUID.valueOf(clearExposedAreaMsg.getZoneGuid());
          var globalOnly = clearExposedAreaMsg.getGlobalOnly();

          Zone zone = server.getCampaign().getZone(zoneGUID);
          if (zone == null) {
            return;
          }

          zone.clearExposedArea(globalOnly);
        });
  }

  private void handle(ClearAllDrawingsMsg clearAllDrawingsMsg) {
    ModelThread.invokeLater(
        () -> {
          var zoneGUID = GUID.valueOf(clearAllDrawingsMsg.getZoneGuid());
          var layer = Zone.Layer.valueOf(clearAllDrawingsMsg.getLayer());

          Zone zone = server.getCampaign().getZone(zoneGUID);
          if (zone == null) {
            return;
          }

          zone.clearDrawables(layer);
        });
  }

  private void handle(ChangeZoneDisplayNameMsg changeZoneDisplayNameMsg, Message msg) {
    ModelThread.invokeLater(
        () -> {
          var zoneGUID = GUID.valueOf(changeZoneDisplayNameMsg.getZoneGuid());
          var name = changeZoneDisplayNameMsg.getName();

          Zone zone = server.getCampaign().getZone(zoneGUID);
          if (zone == null) {
            return;
          }

          zone.setPlayerAlias(name);
          sendToAllClients(msg);
        });
  }

  private void handle(BringTokensToFrontMsg bringTokensToFrontMsg) {
    ModelThread.invokeLater(
        () -> {
          var zoneGUID = GUID.valueOf(bringTokensToFrontMsg.getZoneGuid());
          var tokenSet =
              bringTokensToFrontMsg.getTokenGuidsList().stream()
                  .map(GUID::valueOf)
                  .collect(Collectors.toSet());

          Zone zone = server.getCampaign().getZone(zoneGUID);
          if (zone == null) {
            return;
          }

          // Get the tokens to update
          List<Token> tokenList = new ArrayList<>();
          for (GUID tokenGUID : tokenSet) {
            Token token = zone.getToken(tokenGUID);
            if (token != null) {
              tokenList.add(token);
            }
          }
          // Arrange
          tokenList.sort(Zone.TOKEN_Z_ORDER_COMPARATOR);

          // Update
          int z = zone.getLargestZOrder() + 1;
          for (Token token : tokenList) {
            token.setZOrder(z++);
          }
          // Broadcast
          for (Token token : tokenList) {
            var putTokenMsg =
                PutTokenMsg.newBuilder().setZoneGuid(zoneGUID.toString()).setToken(token.toDto());
            sendToAllClients(Message.newBuilder().setPutTokenMsg(putTokenMsg).build());
          }
          zone.sortZOrder(); // update new ZOrder on server zone
        });
  }

  private void handle(UpdateMaskTopologyMsg updateTopologyMsg) {
    ModelThread.invokeLater(
        () -> {
          var zoneGUID = GUID.valueOf(updateTopologyMsg.getZoneGuid());
          var area = Mapper.map(updateTopologyMsg.getArea());
          var erase = updateTopologyMsg.getErase();
          var topologyType = Zone.TopologyType.valueOf(updateTopologyMsg.getType().name());

          Zone zone = server.getCampaign().getZone(zoneGUID);
          if (zone == null) {
            return;
          }

          zone.updateMaskTopology(area, erase, topologyType);
        });
  }

  private void handle(BootPlayerMsg bootPlayerMsg) {
    // And just to be sure, remove them from the server
    server.bootPlayer(bootPlayerMsg.getPlayerName());
  }

  private void handle(String id, UpdatePlayerStatusMsg updatePlayerStatusMsg) {
    var playerName = updatePlayerStatusMsg.getPlayer();
    var zoneId =
        updatePlayerStatusMsg.getZoneGuid().equals("")
            ? null
            : GUID.valueOf(updatePlayerStatusMsg.getZoneGuid());
    var loaded = updatePlayerStatusMsg.getLoaded();
    server.updatePlayerStatus(playerName, zoneId, loaded);
  }

  private void handle(SetWallTopologyMsg setWallTopologyMsg) {
    ModelThread.invokeLater(
        () -> {
          var zoneId = new GUID(setWallTopologyMsg.getZoneGuid());
          var topology = WallTopology.fromDto(setWallTopologyMsg.getTopology());

          var zone = server.getCampaign().getZone(zoneId);
          if (zone == null) {
            log.warn("Failed to find zone with id {}", zoneId);
            return;
          }

          zone.replaceWalls(topology);
        });
  }

  private void handle(UpdateWallDataMsg updateWallDataMsg) {
    ModelThread.invokeLater(
        () -> {
          var zoneId = new GUID(updateWallDataMsg.getZoneGuid());
          var wall = Wall.fromDto(updateWallDataMsg.getWall());

          var zone = server.getCampaign().getZone(zoneId);
          if (zone == null) {
            log.warn("Failed to find zone with id {}", zoneId);
            return;
          }

          zone.updateWall(wall);
        });
  }

  private void handle(PutLookupTableMsg msg) {
    ModelThread.invokeLater(
        () -> {
          var table = LookupTable.fromDto(msg.getTable());
          server.getCampaign().getLookupTableMap().put(table.getName(), table);
        });
  }

  private void handle(DeleteLookupTableMsg msg) {
    ModelThread.invokeLater(
        () -> {
          server.getCampaign().getLookupTableMap().remove(msg.getTableName());
        });
  }

  private void handle(SetShowCoordinatesMsg msg) {
    ModelThread.invokeLater(
        () -> {
          var zoneGUID = GUID.valueOf(msg.getZoneGuid());
          Zone.ShowCoordinates showCoordinates =
              Zone.ShowCoordinates.valueOf(msg.getShowCoordinates().name());

          var zone = server.getCampaign().getZone(zoneGUID);
          if (zone == null) {
            return;
          }

          zone.setShowCoordinates(showCoordinates);
        });
  }

  private void sendToClients(String excludedId, Message message) {
    server.broadcastMessage(new String[] {excludedId}, message);
  }

  private void sendToAllClients(Message message) {
    server.broadcastMessage(message);
  }

  private void getAsset(String id, MD5Key assetID) {
    if (assetID == null) {
      return;
    }

    var producer = createAssetProducer(assetID);
    if (producer == null) {
      // The cache file is written in the background, so an asset that was just added may only be
      // in memory for now. Send that copy if there is one.
      Asset asset = AssetManager.hasAssetInMemory(assetID) ? AssetManager.getAsset(assetID) : null;
      if (asset == null || asset.getData() == null || asset.getData().length == 0) {
        // Sending an empty asset will cause a failure of the image to load on the client side,
        // showing a broken image instead of blowing up
        asset = Asset.createBrokenImageAsset(assetID);
      }
      var msg = PutAssetMsg.newBuilder().setAsset(asset.toDto());
      server.sendMessage(id, Message.newBuilder().setPutAssetMsg(msg).build());
    } else {
      var msg = StartAssetTransferMsg.newBuilder().setHeader(producer.getHeader().toDto());
      server.sendMessage(
          id,
          MapToolConstants.Channel.IMAGE,
          Message.newBuilder().setStartAssetTransferMsg(msg).build());
      server.addAssetProducer(id, producer);
    }
  }

  private @Nullable AssetProducer createAssetProducer(MD5Key assetID) {
    AssetInfo assetInfo = AssetManager.getAssetInfo(assetID);

    File file = AssetManager.getAssetCacheFile(assetID);
    if (file == null) {
      log.warn("Unable to find file for AssetProducer for asset {}", assetID);
      return null;
    }

    try {
      var chunkSize = 5 * 1024; /* 5 KiB chunks */
      return new AssetProducer(
          assetID, assetInfo.name(), AssetManager.getAssetCacheFile(assetID), chunkSize);
    } catch (IOException e) {
      log.warn("Unable to create AssetProducer for asset {}", assetID);
      return null;
    }
  }

  private void putToken(String clientId, GUID zoneGUID, Token token) {
    Zone zone = server.getCampaign().getZone(zoneGUID);
    if (zone == null) {
      return;
    }

    int zOrder = 0;
    boolean newToken = zone.getToken(token.getId()) == null;
    // Set z-order for new tokens
    if (newToken) {
      zOrder = zone.getLargestZOrder() + 1;
      token.setZOrder(zOrder);
    }
    zone.putToken(token);
    if (newToken) {
      // don't send whole token back to sender, instead just send new ZOrder
      var msg =
          UpdateTokenMsg.newBuilder()
              .setZoneGuid(zoneGUID.toDto())
              .setTokenGuid(token.getId().toDto())
              .addUpdate(TokenUpdateDto.newBuilder().setSetZ(zOrder));
      server.sendMessage(clientId, Message.newBuilder().setUpdateTokenPropertyMsg(msg).build());
    }
  }

  /**
   * Applies a change of a zone's board to the server's own copy of the zone, so that a client that
   * joins later is sent the board as it is now. {@code ServerCommand.setBoard} sends the board's
   * asset to the server before this message.
   *
   * @param msg the message describing the new board
   */
  private void handle(SetBoardMsg msg) {
    ModelThread.invokeLater(
        () -> {
          var zoneGUID = GUID.valueOf(msg.getZoneGuid());
          var assetId = new MD5Key(msg.getAssetId());
          var position = Mapper.map(msg.getPoint());
          var scaleX = msg.getScaleX();
          var scaleY = msg.getScaleY();

          var zone = server.getCampaign().getZone(zoneGUID);
          if (zone == null) {
            return;
          }

          zone.setBoard(assetId, position, (float) scaleX, (float) scaleY);
        });
  }
}
