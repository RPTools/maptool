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

import com.google.protobuf.StringValue;
import java.awt.Color;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.geom.Area;
import java.util.*;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import javax.swing.*;
import net.rptools.lib.GeometryUtil;
import net.rptools.lib.MD5Key;
import net.rptools.lib.StringUtil;
import net.rptools.maptool.client.AppUtil;
import net.rptools.maptool.client.MapTool;
import net.rptools.maptool.client.tool.drawing.UndoPerZone;
import net.rptools.maptool.client.ui.MapToolFrame;
import net.rptools.maptool.client.ui.zone.PlayerView;
import net.rptools.maptool.client.ui.zone.ZoneView;
import net.rptools.maptool.client.ui.zone.renderer.ZoneRenderer;
import net.rptools.maptool.events.MapToolEventBus;
import net.rptools.maptool.language.I18N;
import net.rptools.maptool.model.InitiativeList.TokenInitiative;
import net.rptools.maptool.model.Token.TerrainModifierOperation;
import net.rptools.maptool.model.drawing.Drawable;
import net.rptools.maptool.model.drawing.DrawableColorPaint;
import net.rptools.maptool.model.drawing.DrawablePaint;
import net.rptools.maptool.model.drawing.DrawableTexturePaint;
import net.rptools.maptool.model.drawing.DrawablesGroup;
import net.rptools.maptool.model.drawing.DrawnElement;
import net.rptools.maptool.model.drawing.Pen;
import net.rptools.maptool.model.player.Player;
import net.rptools.maptool.model.tokens.TokenMacroChanged;
import net.rptools.maptool.model.tokens.TokenPanelChanged;
import net.rptools.maptool.model.topology.MaskTopology;
import net.rptools.maptool.model.topology.Wall;
import net.rptools.maptool.model.topology.WallTopology;
import net.rptools.maptool.model.zones.BoardChanged;
import net.rptools.maptool.model.zones.DrawableAdded;
import net.rptools.maptool.model.zones.DrawableRemoved;
import net.rptools.maptool.model.zones.FogChanged;
import net.rptools.maptool.model.zones.GridChanged;
import net.rptools.maptool.model.zones.InitiativeListChanged;
import net.rptools.maptool.model.zones.LabelAdded;
import net.rptools.maptool.model.zones.LabelChanged;
import net.rptools.maptool.model.zones.LabelRemoved;
import net.rptools.maptool.model.zones.MaskTopologyChanged;
import net.rptools.maptool.model.zones.TokenEdited;
import net.rptools.maptool.model.zones.TokensAdded;
import net.rptools.maptool.model.zones.TokensChanged;
import net.rptools.maptool.model.zones.TokensRemoved;
import net.rptools.maptool.model.zones.WallTopologyChanged;
import net.rptools.maptool.model.zones.ZoneLightingChanged;
import net.rptools.maptool.server.Mapper;
import net.rptools.maptool.server.proto.DrawnElementListDto;
import net.rptools.maptool.server.proto.TopologyTypeDto;
import net.rptools.maptool.server.proto.ZoneDto;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * This object represents the maps that will appear for placement of {@link Token}s.
 *
 * <p>Note: When adding new fields to this class, make sure to add functionality to the constructor,
 * {@link #imported()}, {@link #optimize()}, and {@link #readResolve()} to ensure they are properly
 * initialized for maximum compatibility.
 */
public class Zone {

  private static final Logger log = LogManager.getLogger(Zone.class);

  /** The vision type (OFF, DAY, NIGHT). */
  public enum VisionType {
    OFF("visionType.OFF"),
    DAY("visionType.DAY"),
    NIGHT("visionType.NIGHT");

    private final String displayNameKey;

    VisionType(String displayNameKey) {
      this.displayNameKey = displayNameKey;
    }

    @Override
    public String toString() {
      return I18N.getString(displayNameKey);
    }
  }

  /** How lights should be rendered into the zone. */
  public enum LightingStyle {
    /** Lights are to be rendered as part of the map's environment, approximation illumination. */
    ENVIRONMENTAL("lightingStyle.ENVIRONMENTAL"),
    /** Lights are to be alpha-composited on top of the map. */
    OVERTOP("lightingStyle.OVERTOP");

    private final String displayNameKey;

    LightingStyle(String displayNameKey) {
      this.displayNameKey = displayNameKey;
    }

    @Override
    public String toString() {
      return I18N.getString(displayNameKey);
    }
  }

  /** The type of layer (TOKEN, GM, OBJECT or BACKGROUND). */
  public enum Layer {
    TOKEN("layer.token"),
    GM("layer.gm"),
    OBJECT("layer.object"),
    BACKGROUND("layer.background");

    public ZoneDto.LayerDto toDto() {
      return switch (this) {
        case TOKEN -> ZoneDto.LayerDto.TOKEN;
        case GM -> ZoneDto.LayerDto.HIDDEN;
        case OBJECT -> ZoneDto.LayerDto.OBJECT;
        case BACKGROUND -> ZoneDto.LayerDto.BACKGROUND;
      };
    }

    public static Layer fromDto(ZoneDto.LayerDto dto) {
      return switch (dto) {
        case TOKEN -> TOKEN;
        case HIDDEN -> GM;
        case OBJECT -> OBJECT;
        case BACKGROUND -> BACKGROUND;
        case UNRECOGNIZED -> {
          log.warn("Received unrecognized layer. Defaulting to {}", TOKEN.name());
          yield TOKEN;
        }
      };
    }

    /**
     * Gets the layer that players should be on by default.
     *
     * <p>This layer is also used a fallback in cases where player behaviour does not have a clear
     * or correct layer associated with it.
     *
     * @return The layer that players should be on by default.
     */
    public static Layer getDefaultPlayerLayer() {
      return TOKEN;
    }

    /**
     * Gets the layer that drawings should be on by default.
     *
     * <p>This layer is also used a fallback in cases where the correct layer is not clear.
     *
     * @return The layer that drawings should be on by default.
     */
    public static Layer getDefaultDrawingLayer() {
      return BACKGROUND;
    }

    /**
     * Similar to valueof(), but allows alternative names.
     *
     * @param name The name to look up. In addition to the constant names, can also be "HIDDEN".
     *     Must be uppercase or it will not match anything.
     * @return The layer matching {@code name}.
     * @throws java.lang.IllegalArgumentException If {@code name} does not name a layer.
     */
    public static Layer getByName(String name) throws IllegalArgumentException {
      if (name.equals("HIDDEN")) {
        return GM;
      }

      return valueOf(name);
    }

    private final String displayNameKey;

    Layer(String displayNameKey) {
      this.displayNameKey = displayNameKey;
    }

    @Override
    public String toString() {
      return I18N.getString(displayNameKey);
    }

    /**
     * Check if this layer is for tokens.
     *
     * <p>A token represents a creature / character / actor rather than something that is part of
     * the environment. Tokens can be grouped into PCs and NPCs.
     *
     * <p>Although today it is true that `isTokenLayer() == !isStampLayer()`, that may not be true
     * when new layers are added. Use the method that says what you mean!
     *
     * @return {@code true} if {@code Token} instances on this layer are considered tokens.
     */
    public boolean isTokenLayer() {
      return this == TOKEN;
    }

    /**
     * Check if this layer is for stamps.
     *
     * <p>Although today it is true that `isStampLayer() == !isTokenLayer()`, that may not be true
     * when new layers are added. Use the method that says what you mean!
     *
     * @return {@code true} if {@code Token} instances on this layer are considered stamps.
     */
    public boolean isStampLayer() {
      return this != TOKEN;
    }

    /**
     * Check if the layer is for markers.
     *
     * <p>A marker is a token that can have its notes displayed when clicked while on a token layer.
     *
     * @return {@code true} if {@code Token} instances on this layer can be considered markers.
     */
    public boolean isMarkerLayer() {
      return this != TOKEN;
    }

    /**
     * @return {@code true} if players are allowed to have this layer as their active layer.
     */
    public boolean isPlayerLayer() {
      return this == TOKEN;
    }

    /**
     * @return {@code true} if this tokens and drawables on this layer should be rendered for
     *     players.
     */
    public boolean isVisibleToPlayers() {
      return this != GM;
    }

    /**
     * @return {@code true} if a walker can be used when dragging tokens on this layer.
     */
    public boolean supportsWalker() {
      return this == TOKEN;
    }

    /**
     * @return {@code true} if vision and FoW is supported on this layer.
     */
    public boolean supportsVision() {
      return this == TOKEN;
    }

    /**
     * Check if tokens on this layer - when snap-to-grid is enabled - should keep their center fixed
     * during resizing. Otherwise, the top-left corner is used.
     *
     * @return {@code true} if the {@code Token} instances on the layer should be resized relative
     *     to their center rather than their corner.
     */
    public boolean isSnapToGridAtCenter() {
      return this != BACKGROUND;
    }

    /**
     * Check whether a "drag" via the arrow keys should be ended each step.
     *
     * <p>If not, the drag must be ended explicitly with all steps constituting a path just like an
     * actual drag with the mouse.
     *
     * @return {@code true} if key-based drags should be ended each step.
     */
    public boolean oneStepKeyDrag() {
      return this == BACKGROUND;
    }

    /**
     * @return {@code true} if tokens added to this layer can have their shape guessed from their
     *     image.
     */
    public boolean supportsGuessingTokenShape() {
      return this == TOKEN;
    }
  }

  /** The selection type (PC, NPC, ALL, GM). */
  public enum TokenSelection {
    PC,
    NPC,
    ALL,
    GM
  }

  /** Control how A* Pathfinding distances is rounded off due to terrain costs */
  public enum AStarRoundingOptions {
    NONE("Zone.AStarRoundingOptions.NONE"),
    CELL_UNIT("Zone.AStarRoundingOptions.CELL_UNIT"),
    INTEGER("Zone.AStarRoundingOptions.INTEGER");

    private final String displayNameKey;

    AStarRoundingOptions(String displayNameKey) {
      this.displayNameKey = displayNameKey;
    }

    @Override
    public String toString() {
      return I18N.getString(displayNameKey);
    }
  }

  public enum TopologyType {
    WALL_VBL,
    HILL_VBL,
    PIT_VBL,
    COVER_VBL,
    MBL;

    public TopologyTypeDto toDto() {
      return switch (this) {
        case WALL_VBL -> TopologyTypeDto.WALL_VBL;
        case HILL_VBL -> TopologyTypeDto.HILL_VBL;
        case PIT_VBL -> TopologyTypeDto.PIT_VBL;
        case COVER_VBL -> TopologyTypeDto.COVER_VBL;
        case MBL -> TopologyTypeDto.MBL;
      };
    }

    public static TopologyType fromDto(TopologyTypeDto dto) {
      return switch (dto) {
        case WALL_VBL -> WALL_VBL;
        case HILL_VBL -> HILL_VBL;
        case PIT_VBL -> PIT_VBL;
        case COVER_VBL -> COVER_VBL;
        case MBL -> MBL;
        case UNRECOGNIZED -> {
          log.warn("Received unrecognized type. Defaulting to {}", WALL_VBL.name());
          yield WALL_VBL;
        }
      };
    }
  }

  /**
   * Enum for who can be shown grid coordinates on this zone.
   *
   * <p>Note: This enum's names may seem verbose but necessary to avoid {@code .proto} generation
   * clashes with other enum names under {@code ZoneDto}'s other descendant enum Dtos.
   */
  public enum ShowCoordinates {
    SHOW_COORDS_TO_ALL("all"),
    SHOW_COORDS_TO_GM_ONLY("gm_only"),
    SHOW_COORDS_TO_NONE("none");

    /**
     * standardised shorthand for use in related MTScript function parameters, given the verbose
     * enum names
     */
    private final String option;

    /** used for labels within related UI components (e.g. comboboxes) */
    private final String displayName;

    ShowCoordinates(String option) {
      this.option = option;
      this.displayName = I18N.getString("Zone.ShowCoordinates." + name());
    }

    public String getOption() {
      return option;
    }

    /**
     * Get the enum value from the option.
     *
     * @param option the option
     * @return an Optional containing the enum value if found, or empty
     */
    public static Optional<ShowCoordinates> fromOption(String option) {
      return Arrays.stream(values())
          .filter(value -> value.option.equalsIgnoreCase(option))
          .findFirst();
    }

    /**
     * Evaluation of whether map coordinates should be shown or not based on the enum and {@link
     * Player.Role}.
     *
     * @param role the player role
     * @return true (i.e. show) / false (i.e. do not show)
     */
    public boolean shouldShow(Player.Role role) {
      return switch (this) {
        case SHOW_COORDS_TO_ALL -> true;
        case SHOW_COORDS_TO_GM_ONLY -> Player.Role.GM == role;
        case SHOW_COORDS_TO_NONE -> false;
      };
    }

    /**
     * List valid options, used in error reporting and resolution guidance.
     *
     * @return a list of valid options
     */
    public static List<String> validOptions() {
      return Arrays.stream(values()).map(ShowCoordinates::getOption).toList();
    }

    @Override
    public String toString() {
      return displayName;
    }
  }

  public static final int DEFAULT_TOKEN_VISION_DISTANCE = 250; // In units
  public static final int DEFAULT_PIXELS_CELL = 50;
  public static final int DEFAULT_UNITS_PER_CELL = 5;

  public static final DrawablePaint DEFAULT_FOG = new DrawableColorPaint(Color.black);

  private long creationTime = System.currentTimeMillis();

  private GUID id = new GUID(); // Ideally would be 'final', but that complicates imported()

  private Grid grid;
  private int gridColor = Color.black.getRGB();
  private float imageScaleX = 1;
  private float imageScaleY = 1;

  private int tokenVisionDistance = DEFAULT_TOKEN_VISION_DISTANCE;

  private double unitsPerCell = DEFAULT_UNITS_PER_CELL;
  private AStarRoundingOptions aStarRounding = AStarRoundingOptions.NONE;

  // region Keeping these for serialization only. Otherwise, use {@link #drawablesByLayer} instead.
  @Deprecated private @Nonnull LinkedList<DrawnElement> drawables = new LinkedList<DrawnElement>();

  @Deprecated
  private @Nonnull LinkedList<DrawnElement> gmDrawables = new LinkedList<DrawnElement>();

  @Deprecated
  private @Nonnull LinkedList<DrawnElement> objectDrawables = new LinkedList<DrawnElement>();

  @Deprecated
  private @Nonnull LinkedList<DrawnElement> backgroundDrawables = new LinkedList<DrawnElement>();

  // endregion
  // Contains the above lists, but in an easily accessible map.
  private transient @Nonnull Map<Layer, LinkedList<DrawnElement>> drawablesByLayer;

  private final Map<GUID, Label> labels = new LinkedHashMap<GUID, Label>();

  /**
   * Map each token GUID to the corresponding token.
   *
   * <p>Invariant: {@code tokenMap.values().stream().allMatch(t -> t.getZone() == this)}
   */
  private final Map<GUID, Token> tokenMap = new HashMap<GUID, Token>();

  /** Map each token GUID to its exposed area metadata */
  private Map<GUID, ExposedAreaMetaData> exposedAreaMeta = new HashMap<GUID, ExposedAreaMetaData>();

  /** Token list ordered by Z. */
  private final List<Token> tokenOrderedList = new LinkedList<Token>();

  private InitiativeList initiativeList = new InitiativeList(this);

  /** The global exposed area. */
  private Area exposedArea = new Area();

  private boolean hasFog;
  private DrawablePaint fogPaint;
  private transient UndoPerZone undo;

  // region Topology masks

  /**
   * The Wall VBL topology of the zone. Does not include token Wall VBL. Should really be called
   * wallVbl.
   */
  private Area topology = new Area();

  /** The Hill VBL topology of the zone. Does not include token Hill VBL. */
  private Area hillVbl = new Area();

  /** The Pit VBL topology of the zone. Does not include token Pit VBL. */
  private Area pitVbl = new Area();

  /** The Cover VBL topology of the zone. Does not include token Cover VBL. */
  private Area coverVbl = new Area();

  /** The MBL topology of the zone. Does not include token MBL. Should really be called mbl. */
  private Area topologyTerrain = new Area();

  // endregion

  // The new take on topology.
  private WallTopology walls = new WallTopology();

  // The 'board' layer, at the very bottom of the layer stack.
  // Itself has two sub-layers:
  // The top one is an optional texture, typically a pre-drawn map.
  // The bottom one is either an infinitely tiling texture or a color.
  private DrawablePaint backgroundPaint;
  private MD5Key mapAsset;
  private Point boardPosition = new Point(0, 0);

  /**
   * @deprecated This is a rendering concern and so has been removed from the model.
   */
  @Deprecated private boolean drawBoard = true;

  /**
   * @deprecated This is a rendering concern and so has been removed from the model.
   */
  @Deprecated private boolean boardChanged = false;

  // Lee: adding extra property to determine FoW exposure method
  // Jamz: Changed to transient to allow backwards compatibility of campaign
  // files & changed default to on
  private transient boolean exposeFogAtWaypoints = false;

  private String name;
  private String playerAlias;
  private boolean isVisible;

  /** The VisionType of the zone. OFF, DAY or NIGHT. */
  private VisionType visionType = VisionType.OFF;

  private LightingStyle lightingStyle = LightingStyle.OVERTOP;

  private TokenSelection tokenSelection = TokenSelection.ALL;

  private ShowCoordinates showCoordinates = ShowCoordinates.SHOW_COORDS_TO_ALL;

  // These are transitionary properties, very soon the width and height won't matter
  private int height;
  private int width;

  private transient Map<String, Integer> tokenNumberCache;

  {
    drawablesByLayer = new EnumMap<>(Layer.class);
    drawablesByLayer.put(Layer.TOKEN, drawables);
    drawablesByLayer.put(Layer.GM, gmDrawables);
    drawablesByLayer.put(Layer.OBJECT, objectDrawables);
    drawablesByLayer.put(Layer.BACKGROUND, backgroundDrawables);
  }

  public Zone() {
    undo = new UndoPerZone(this); // registers as ModelChangeListener for drawables...
  }

  public void setBackgroundPaint(DrawablePaint paint) {
    backgroundPaint = paint;
  }

  public void setBackgroundAsset(MD5Key id) {}

  public MD5Key getBackgroundAsset() {
    return ((DrawableTexturePaint) getBackgroundPaint()).getAssetId();
  }

  public void setTokenVisionDistance(int units) {
    tokenVisionDistance = units;
  }

  public int getTokenVisionDistance() {
    return tokenVisionDistance;
  }

  public VisionType getVisionType() {
    return visionType;
  }

  public void setVisionType(VisionType visionType) {
    this.visionType = visionType;
  }

  public LightingStyle getLightingStyle() {
    return lightingStyle;
  }

  public void setLightingStyle(LightingStyle lightingStyle) {
    this.lightingStyle = lightingStyle;
    new MapToolEventBus().getMainEventBus().post(new ZoneLightingChanged(this));
  }

  public TokenSelection getTokenSelection() {
    return tokenSelection;
  }

  public void setTokenSelection(TokenSelection tokenSelection) {
    this.tokenSelection = tokenSelection;
  }

  public void setFogPaint(DrawablePaint paint) {
    fogPaint = paint;
  }

  public ShowCoordinates getShowCoordinates() {
    return showCoordinates;
  }

  public void setShowCoordinates(ShowCoordinates showCoordinates) {
    this.showCoordinates = showCoordinates;
  }

  /**
   * @return name of the zone
   */
  public @Nonnull String getName() {
    return name;
  }

  /**
   * @return The zone's player alias, if set. Otherwise {@code null}.
   */
  public @Nullable String getPlayerAlias() {
    return playerAlias;
  }

  /**
   * Get the name of the map to show to players.
   *
   * <p>If a player alias is set, that will be used as the display name. Otherwise the name is used
   * as the display name.
   *
   * @return The name of the map that should be shown to players.
   */
  public @Nonnull String getDisplayName() {
    return Objects.requireNonNullElse(playerAlias, name);
  }

  public void setName(String name) {
    this.name = name;
  }

  public void setPlayerAlias(String playerAlias) {
    this.playerAlias =
        playerAlias == null || playerAlias.equals("") || playerAlias.equals(name)
            ? null
            : playerAlias;
  }

  @Override
  public String toString() {
    if (!MapTool.getPlayer().isGM()) {
      return getDisplayName();
    } else if (playerAlias == null || name.equals(playerAlias)) {
      return name;
    } else {
      return playerAlias + " (" + name + ")";
    }
  }

  public DrawablePaint getBackgroundPaint() {
    return backgroundPaint;
  }

  public DrawablePaint getFogPaint() {
    return fogPaint != null ? fogPaint : DEFAULT_FOG;
  }

  /**
   * Create a new zone with old zone's properties and with new token ids.
   *
   * <p>JFJ 2010-10-27 Don't forget that since there are new zones AND new tokens created here from
   * the old one being passed in, if you have any data that needs to transfer over, you will need to
   * manually copy it as is done below for various items.
   *
   * @param zone The zone to copy.
   */
  public Zone(Zone zone) {
    this(zone, false);
  }

  /**
   * Create a new zone with old zone's properties.
   *
   * @param zone The zone to copy from.
   * @param keepIds Should the token ids stay the same.
   */
  public Zone(Zone zone, boolean keepIds) {
    if (keepIds) {
      this.id = zone.getId();
      this.creationTime = zone.creationTime;
    }

    backgroundPaint = zone.backgroundPaint;
    mapAsset = zone.mapAsset;
    fogPaint = zone.fogPaint;
    visionType = zone.visionType;
    lightingStyle = zone.lightingStyle;
    showCoordinates = zone.showCoordinates;

    undo = new UndoPerZone(this); // Undo/redo manager isn't copied
    setName(zone.getName());

    try {
      grid = (Grid) zone.grid.clone();
      grid.setZone(this);
    } catch (CloneNotSupportedException cnse) {
      MapTool.showError("Trying to copy the zone's grid; no grid assigned", cnse);
    }
    gridColor = zone.gridColor;
    unitsPerCell = zone.unitsPerCell;
    tokenVisionDistance = zone.tokenVisionDistance;
    imageScaleX = zone.imageScaleX;
    imageScaleY = zone.imageScaleY;
    playerAlias = zone.playerAlias;

    for (final var entry : drawablesByLayer.entrySet()) {
      final var otherDrawables = zone.drawablesByLayer.get(entry.getKey());
      final var thisDrawables = entry.getValue();

      for (final var element : otherDrawables) {
        final var copy = new DrawnElement(element);
        if (!keepIds) {
          copy.getDrawable().setId(new GUID());
        }
        thisDrawables.add(copy);
      }
    }

    if (!zone.labels.isEmpty()) {
      for (GUID guid : zone.labels.keySet()) {
        this.putLabel(new Label(zone.labels.get(guid)));
      }
    }
    exposedAreaMeta = new HashMap<GUID, ExposedAreaMetaData>(zone.exposedAreaMeta.size() * 4 / 3);

    // Copy the tokens, save a map between old and new for the initiative list.
    if (zone.initiativeList == null) {
      zone.initiativeList = new InitiativeList(zone);
    }
    Object[][] saveInitiative = new Object[zone.initiativeList.getSize()][2];
    initiativeList.setZone(null);

    if (zone.tokenMap != null && !zone.tokenMap.isEmpty()) {
      for (GUID oldGUID : zone.tokenMap.keySet()) {
        Token old = zone.tokenMap.get(oldGUID);
        Token token = new Token(old, keepIds); // keep old ids at server start
        if (old.getExposedAreaGUID() != null) {
          // Update the TEA on the new map, since we have the Token object available...
          ExposedAreaMetaData eamd = zone.getExposedAreaMetaData(old.getExposedAreaGUID());
          if (eamd != null) {
            exposeArea(eamd.getExposedAreaHistory(), token);
          }
        }
        putToken(token);
        List<Integer> list = zone.initiativeList.indexOf(old);
        for (Integer index : list) {
          saveInitiative[index][0] = token;
          saveInitiative[index][1] = zone.initiativeList.getTokenInitiative(index);
        }
      }
    }
    // Set the initiative list using the newly create tokens.
    // We also have to work around old campaign issues where there may be empty positions in the
    // initiative list
    int newCurrent = -1;
    int oldCurrent = zone.initiativeList.getCurrent();
    if (saveInitiative.length > 0) {
      int newInd = 0;
      for (int i = 0; i < saveInitiative.length; i++) {
        Token token = (Token) saveInitiative[i][0];
        if (token != null) {
          initiativeList.insertToken(newInd, token);
          TokenInitiative ti = initiativeList.getTokenInitiative(newInd);
          TokenInitiative oldti = (TokenInitiative) saveInitiative[i][1];
          ti.setHolding(oldti.isHolding());
          ti.setState(oldti.getState());
          if (oldCurrent == i) {
            newCurrent = newInd;
          }
          newInd++;
        }
      }
    }
    initiativeList.setZone(this);
    initiativeList.setCurrent(newCurrent);
    initiativeList.setRound(zone.initiativeList.getRound());
    initiativeList.setHideNPC(zone.initiativeList.isHideNPC());

    boardPosition = (Point) zone.boardPosition.clone();
    exposedArea = (Area) zone.exposedArea.clone();

    topology = new Area(zone.topology);
    hillVbl = new Area(zone.hillVbl);
    pitVbl = new Area(zone.pitVbl);
    coverVbl = new Area(zone.coverVbl);
    topologyTerrain = new Area(zone.topologyTerrain);
    walls = new WallTopology(zone.walls);

    aStarRounding = zone.aStarRounding;
    isVisible = zone.isVisible;
    hasFog = zone.hasFog;
  }

  public GUID getId() {
    return id;
  }

  /**
   * Should be invoked only when a Zone has been imported from an external source and needs to be
   * cleaned up before being used.
   */
  public void imported() {
    initiativeList.clearModel();
  }

  public int getHeight() {
    return height;
  }

  public void setHeight(int height) {
    this.height = height;
  }

  public int getWidth() {
    return width;
  }

  public void setWidth(int width) {
    this.width = width;
  }

  public boolean isVisible() {
    return isVisible;
  }

  public void setVisible(boolean isVisible) {
    this.isVisible = isVisible;
  }

  public void setGrid(Grid grid) {
    this.grid = grid;
    grid.setZone(this);
    // invoke later to prevent firing with null zone during initialisation
    SwingUtilities.invokeLater(
        () -> new MapToolEventBus().getMainEventBus().post(new GridChanged(this)));
  }

  public Grid getGrid() {
    return grid;
  }

  public int getGridColor() {
    return gridColor;
  }

  public void setGridColor(int color) {
    gridColor = color;
  }

  // region Map image

  private void boardChanged() {
    new MapToolEventBus()
        .getMainEventBus()
        .post(new BoardChanged(this, mapAsset, boardPosition, imageScaleX, imageScaleY));
  }

  public void setBoard(MD5Key asset, Point position, float scaleX, float scaleY) {
    mapAsset = asset;
    boardPosition.setLocation(position);
    this.imageScaleX = scaleX;
    this.imageScaleY = scaleY;
    boardChanged();
  }

  public MD5Key getMapAssetId() {
    return mapAsset;
  }

  public void setMapAssetId(MD5Key id) {
    setBoard(id, boardPosition, imageScaleX, imageScaleY);
  }

  public int getBoardX() {
    return boardPosition.x;
  }

  public int getBoardY() {
    return boardPosition.y;
  }

  public void setBoardPosition(Point position) {
    setBoard(mapAsset, position, imageScaleX, imageScaleY);
  }

  public float getImageScaleX() {
    return imageScaleX;
  }

  public void setImageScale(float scaleX, float scaleY) {
    setBoard(mapAsset, boardPosition, scaleX, scaleY);
  }

  public float getImageScaleY() {
    return imageScaleY;
  }

  // endregion

  //
  // Fog
  //
  public boolean hasFog() {
    return hasFog;
  }

  public void setHasFog(boolean flag) {
    hasFog = flag;
    new MapToolEventBus().getMainEventBus().post(new FogChanged(this));
  }

  /**
   * Determines whether the given ZonePoint is visible when using the specified PlayerView. This
   * currently includes checking the following criteria:
   *
   * <ol>
   *   <li>If fog is turned off, return true.
   *   <li>If the view is a GM view, return true.
   *   <li>If Vision is <b>Day</b> or <b>Night</b> and we're not using IndividualFOW, return
   *       intersection of point with exposedArea.
   *   <li>If Vision is off or we ARE using IndividualFOW, combine exposed areas of all owned tokens
   *       (with HasSight==true) and return intersection of point with the combined area.
   * </ol>
   *
   * @param point the ZonePoint to test.
   * @param view the PlayerView.
   * @return is the point visible?
   */
  public boolean isPointVisible(ZonePoint point, PlayerView view) {
    if (!hasFog() || view.isGMView()) {
      return true;
    }
    if (MapTool.getServerPolicy().isUseIndividualFOW() && getVisionType() != VisionType.OFF) {
      Area combined = new Area(exposedArea);
      if (view.isUsingTokenView()) {
        for (Token tok : view.getTokens()) { // only owned and HasSight tokens are returned
          ExposedAreaMetaData meta = exposedAreaMeta.get(tok.getExposedAreaGUID());
          if (meta != null) {
            combined.add(meta.getExposedAreaHistory());
          }
        }
      }
      return combined.contains(point.x, point.y);
    } else {
      return exposedArea.contains(point.x, point.y);
    }
  }

  public boolean isEmpty() {
    return drawablesByLayer.values().stream().allMatch(List::isEmpty)
        && tokenOrderedList.isEmpty()
        && labels.isEmpty();
  }

  /**
   * Determines if the passed non-<code>null</code> parameter represents a visible token. The
   * current criteria works like this:
   *
   * <ol>
   *   <li>If the <i>Visible to Players</i> flag is off, return <code>false</code>.
   *   <li>If the fog-of-war for the map is off, return <code>true</code>.
   *   <li>If the player does not own the token and it's <i>Visible to Owner Only</i>, return <code>
   *       false</code>.
   *   <li>If the token's bounds intersect the exposed area for this map, return <code>true</code>.
   * </ol>
   *
   * @param token the token to test.
   * @return is the token visible?
   */
  public boolean isTokenVisible(Token token) {
    if (token == null) {
      return false;
    }

    // Base case, nothing is visible
    if (!token.isVisible()) {
      return false;
    }

    // Base case, everything is visible
    if (!hasFog()) {
      return true;
    }

    // Token is visible to owner only and client isn't that player
    if (token.isVisibleOnlyToOwner() && !AppUtil.playerOwns(token)) {
      return false;
    }

    // Token is visible, and there is fog
    Rectangle tokenSize = token.getFootprintBounds(this);
    Area combined = new Area(exposedArea);
    PlayerView view = MapTool.getFrame().getZoneRenderer(this).getPlayerView();
    if (MapTool.getServerPolicy().isUseIndividualFOW() && getVisionType() != VisionType.OFF) {
      // Jamz: Lets change the logic a bit looking for ownerships
      if (view.isUsingTokenView()) {
        for (Token tok : view.getTokens()) {
          if (!AppUtil.playerOwns(tok)) {
            continue;
          }
          if (exposedAreaMeta.containsKey(tok.getExposedAreaGUID())) {
            combined.add(exposedAreaMeta.get(tok.getExposedAreaGUID()).getExposedAreaHistory());
          }
        }
      }
    }
    return combined.intersects(tokenSize);
  }

  public boolean isTokenFootprintVisible(Token token) {
    if (token == null) {
      return false;
    }
    // Base case, nothing is visible
    if (!token.isVisible()) {
      return false;
    }
    // Base case, everything is visible
    if (!hasFog()) {
      return true;
    }
    if (token.isVisibleOnlyToOwner() && !AppUtil.playerOwns(token)) {
      return false;
    }
    // Token is visible, and there is fog
    Rectangle tokenSize = token.getFootprintBounds(this);
    Area tokenFootprint = getGrid().getTokenCellArea(tokenSize);
    Area combined = new Area(exposedArea);
    PlayerView view = MapTool.getFrame().getZoneRenderer(this).getPlayerView();
    if (MapTool.getServerPolicy().isUseIndividualFOW() && getVisionType() != VisionType.OFF) {
      if (view.isUsingTokenView()) {
        // Should this use FindTokenFunctions.OwnedFilter and zone.getTokenList()?
        for (Token tok : view.getTokens()) {
          if (!AppUtil.playerOwns(tok)) {
            continue;
          }
          if (exposedAreaMeta.containsKey(tok.getExposedAreaGUID())) {
            combined.add(exposedAreaMeta.get(tok.getExposedAreaGUID()).getExposedAreaHistory());
          }
        }
      }
    }
    combined.intersect(tokenFootprint);
    return !combined.isEmpty();
  }

  public WallTopology getWalls() {
    return walls;
  }

  /**
   * Get all masks.
   *
   * <p>This is particularly used for the sake of pathfinding. The provided types will be usually
   * include just {@link TopologyType#MBL}, but based on preferences may also include all VBL types.
   * The {@code exclude} parameter exists so a moving token will not be blocked by its own topology.
   * All other tokens' topology will be included.
   *
   * @param types The type of masks to get.
   * @param excluding The ID of the token to exclude. Meant for pathfinding where a token should not
   *     consider its own MBL.
   * @return
   */
  public List<MaskTopology> getMasks(Set<TopologyType> types, @Nullable GUID excluding) {
    var masks = new ArrayList<MaskTopology>();
    var tokenMasks = getTokenMaskTopologies(excluding);

    for (var type : types) {
      var topologies = tokenMasks.getOrDefault(type, List.of());

      var mapArea = getMaskTopology(type);
      if (mapArea != null) {
        topologies.add(mapArea);
      }

      var union = GeometryUtil.union(topologies);

      masks.addAll(MaskTopology.createFromLegacy(type, union));
    }

    return masks;
  }

  public void replaceWalls(WallTopology walls) {
    this.walls = walls;
    new MapToolEventBus().getMainEventBus().post(new WallTopologyChanged(this));
  }

  public void updateWall(Wall wall) {
    var existingWall = this.walls.getWall(wall.from(), wall.to());

    existingWall.ifPresentOrElse(
        existing -> {
          existing.setData(wall.data());

          new MapToolEventBus().getMainEventBus().post(new WallTopologyChanged(this));
        },
        () -> {
          log.warn("Could not find wall [{}, {}] for updating", wall.from(), wall.to());
        });
  }

  public Area getMaskTopology(TopologyType topologyType) {
    return switch (topologyType) {
      case WALL_VBL -> topology;
      case HILL_VBL -> hillVbl;
      case PIT_VBL -> pitVbl;
      case COVER_VBL -> coverVbl;
      case MBL -> topologyTerrain;
    };
  }

  /**
   * Add the area to the topology, and fire the event TOPOLOGY_CHANGED
   *
   * @param area the area
   * @param topologyType the type of the topology
   */
  public void updateMaskTopology(Area area, boolean erase, TopologyType topologyType) {
    var topology =
        switch (topologyType) {
          case WALL_VBL -> this.topology;
          case HILL_VBL -> hillVbl;
          case PIT_VBL -> pitVbl;
          case COVER_VBL -> coverVbl;
          case MBL -> topologyTerrain;
        };

    if (erase) {
      topology.subtract(area);
    } else {
      topology.add(area);
    }

    new MapToolEventBus().getMainEventBus().post(new MaskTopologyChanged(this));
  }

  /** Fire the event {@link MaskTopologyChanged}. */
  public void tokenMaskTopologyChanged(Collection<TopologyType> types) {
    new MapToolEventBus().getMainEventBus().post(new MaskTopologyChanged(this));
  }

  public Map<TopologyType, List<Area>> getTokenMaskTopologies(@Nullable GUID excluding) {
    var result = new EnumMap<TopologyType, List<Area>>(TopologyType.class);

    for (var type : TopologyType.values()) {
      var topologies = new ArrayList<Area>();
      for (var token : getAllTokens()) {
        if (excluding != null && excluding.equals(token.getId())) {
          continue;
        }

        var tokenArea = token.getTransformedMaskTopology(this, type);
        if (tokenArea != null) {
          topologies.add(tokenArea);
        }
      }
      result.put(type, topologies);
    }

    return result;
  }

  /**
   * Fire the event TOKEN_CHANGED
   *
   * @param token the token that changed
   */
  public void tokenChanged(Token token) {
    new MapToolEventBus()
        .getMainEventBus()
        .post(new TokensChanged(this, Collections.singletonList(token)));
  }

  /**
   * Fire the event TOKEN_MACRO_CHANGED.
   *
   * @param token the token that had its macro changed
   */
  public void tokenMacroChanged(Token token) {
    new MapToolEventBus().getMainEventBus().post(new TokenMacroChanged(token));
  }

  /**
   * Fire the event TOKEN_PANEL_CHANGED.
   *
   * @param token the token that had its panel appearance changed
   */
  public void tokenPanelChanged(Token token) {
    new MapToolEventBus().getMainEventBus().post(new TokenPanelChanged(token));
  }

  /**
   * Clears the global exposed area. Can also clear the exposed area for ALL tokens, including NPC's
   *
   * @param globalOnly should the exposed area of all tokens be also cleared?
   */
  public void clearExposedArea(boolean globalOnly) {
    exposedArea = new Area();
    if (!globalOnly) {
      exposedAreaMeta.clear();
    }
    new MapToolEventBus().getMainEventBus().post(new FogChanged(this));
  }

  /**
   * Clear only exposed area for tokenSet, eg only PC's. Updates the server and other clients.
   *
   * @param tokenSet the set of token GUID to reset
   */
  public void clearExposedArea(Set<GUID> tokenSet) {
    // Jamz: Clear FoW for set tokens only, for use by
    // ExposeVisibleAreaOnlyAction Menu action and exposePCOnlyArea() macro

    for (GUID tea : tokenSet) {
      ExposedAreaMetaData meta = getExposedAreaMetaData(tea);
      if (meta != null) {
        meta.clearExposedAreaHistory();
        Token token = getToken(tea);
        ZoneRenderer zr = MapTool.getFrame().getZoneRenderer(this.getId());
        zr.flush(token);
        setExposedAreaMetaData(token.getExposedAreaGUID(), meta);
        MapTool.serverCommand().updateExposedAreaMeta(getId(), token.getExposedAreaGUID(), meta);
      }
    }

    new MapToolEventBus().getMainEventBus().post(new FogChanged(this));
  }

  /**
   * Expose a FoW area. Add the exposed area to the metadata of the token. If tok is set to null or
   * the settings disable individual FoW, instead add it to the general exposedArea.
   *
   * @param area the area to expose
   * @param tok the token to expose for, or null
   */
  public void exposeArea(Area area, Token tok) {
    if (area == null || area.isEmpty()) {
      return;
    }
    if (tok != null) {
      if (MapTool.isPersonalServer()
          || (MapTool.getServerPolicy().isUseIndividualFOW() && AppUtil.playerOwns(tok))) {
        GUID tea = tok.getExposedAreaGUID();
        ExposedAreaMetaData meta = exposedAreaMeta.get(tea);
        if (meta == null) {
          meta = new ExposedAreaMetaData();
          exposedAreaMeta.put(tea, meta);
        }
        meta.addToExposedAreaHistory(area);
        // The renderer is absent when this zone is not currently displayed -- for example while
        // the AutoSaveManager copies Zones without their ZoneRenderers -- and the frame itself is
        // absent when there is no UI. Exposing fog is model work either way, so neither is a
        // reason to fail; there is simply no view to flush.
        MapToolFrame frame = MapTool.getFrame();
        ZoneRenderer zr = frame == null ? null : frame.getZoneRenderer(this.getId());
        if (zr != null) {
          zr.getZoneView().flush();
        }
        putToken(tok);
        new MapToolEventBus().getMainEventBus().post(new FogChanged(this));
        return;
      }
    }
    exposedArea.add(area);
    new MapToolEventBus().getMainEventBus().post(new FogChanged(this));
  }

  /**
   * Retrieves the selected tokens and adds the passed in area to their exposed area. (Why are we
   * passing in a {@code Set<GUID>} when {@code Set<Token>} would be much more efficient?)
   *
   * @param area the area to expose
   * @param selectedToks the set GUID of selected tokens
   */
  public void exposeArea(Area area, Set<GUID> selectedToks) {
    if (area == null || area.isEmpty()) {
      return;
    }
    if (getVisionType() == VisionType.OFF) {
      // Why is this done here and then again below???
      // And just because Vision==Off doesn't mean we aren't doing IF...
      // Jamz: if this exposedArea isn't done then it breaks getExposedTokens when vision is off...
      exposedArea.add(area);
    }
    if (selectedToks != null
        && !selectedToks.isEmpty()
        && (MapTool.getServerPolicy().isUseIndividualFOW() || MapTool.isPersonalServer())) {
      boolean isAllowed =
          MapTool.getPlayer().isGM() || !MapTool.getServerPolicy().useStrictTokenManagement();
      String playerId = MapTool.getPlayer().getName();
      MapToolFrame frame = MapTool.getFrame();
      ZoneRenderer zr = frame.getZoneRenderer(getId());
      ZoneView zoneView = zr.getZoneView();
      ExposedAreaMetaData meta = null;

      for (GUID guid : selectedToks) {
        Token tok = getToken(guid);
        if (tok == null) {
          continue;
        }
        if ((isAllowed || tok.isOwner(playerId)) && tok.getHasSight()) {
          GUID tea = tok.getExposedAreaGUID();
          meta = exposedAreaMeta.get(tea);
          if (meta == null) {
            meta = new ExposedAreaMetaData();
            exposedAreaMeta.put(tea, meta);
          }
          meta.addToExposedAreaHistory(area);
        }
      }
    } else {
      // Not using IF so add the EA to the GEA instead of a TEA.
      exposedArea.add(area);
    }
    new MapToolEventBus().getMainEventBus().post(new FogChanged(this));
  }

  /**
   * Modifies the global exposed area (GEA) or token exposed by resetting it and then setting it to
   * the contents of the passed in Area and firing a ModelChangeEvent.
   *
   * @param area the area to expose
   * @param selectedToks the selected tokens
   */
  public void setFogArea(Area area, Set<GUID> selectedToks) {
    if (area == null) {
      return;
    }
    if (selectedToks != null && !selectedToks.isEmpty()) {
      List<Token> allToks = new ArrayList<Token>();

      for (GUID guid : selectedToks) {
        allToks.add(getToken(guid));
      }
      for (Token tok : allToks) {
        if (!tok.getHasSight()) {
          continue;
        }
        ExposedAreaMetaData meta = exposedAreaMeta.get(tok.getExposedAreaGUID());
        if (meta == null) {
          meta = new ExposedAreaMetaData();
        }
        meta.clearExposedAreaHistory();
        meta.addToExposedAreaHistory(area);
        exposedAreaMeta.put(tok.getExposedAreaGUID(), meta);
        MapTool.getFrame().getZoneRenderer(this.getId()).getZoneView().flush(tok);
        putToken(tok);
      }
    } else {
      exposedArea.reset();
      exposedArea.add(area);
    }
    new MapToolEventBus().getMainEventBus().post(new FogChanged(this));
  }

  public void hideArea(Area area, Set<GUID> selectedToks) {
    if (area == null) {
      return;
    }
    if (getVisionType() == VisionType.OFF) {
      exposedArea.subtract(area);
    }
    if (selectedToks != null
        && !selectedToks.isEmpty()
        && (MapTool.getServerPolicy().isUseIndividualFOW() || MapTool.isPersonalServer())) {
      List<Token> allToks = new ArrayList<Token>();

      for (GUID guid : selectedToks) {
        allToks.add(getToken(guid));
      }
      for (Token tok : allToks) {
        if (!AppUtil.playerOwns(tok)) {
          continue;
        }
        if (!tok.getHasSight()) {
          continue;
        }
        ExposedAreaMetaData meta = exposedAreaMeta.get(tok.getExposedAreaGUID());
        if (meta == null) {
          meta = new ExposedAreaMetaData();
        }
        meta.removeExposedAreaHistory(area);
        exposedAreaMeta.put(tok.getExposedAreaGUID(), meta);
        MapTool.getFrame().getZoneRenderer(this.getId()).getZoneView().flush(tok);
        putToken(tok);
      }
    } else {
      exposedArea.subtract(area);
    }
    new MapToolEventBus().getMainEventBus().post(new FogChanged(this));
  }

  public long getCreationTime() {
    return creationTime;
  }

  /**
   * Returns the Area of the exposed fog for the current tokens (as determined by view.getTokens()).
   * This means if no tokens are current, the return value is the zone's global exposed fog area. If
   * tokens are returned by getTokens(), their exposed areas are added to the zone's global area and
   * the result is returned.
   *
   * @param view holds whether or not tokens are selected
   * @return the exposed area
   */
  public @Nonnull Area getExposedArea(PlayerView view) {
    Area combined = new Area(exposedArea);

    // Don't need to worry about StrictTokenOwnership since the PlayerView only contains tokens we
    // own by calling
    // AppUtil.playerOwns()
    if (!view.isUsingTokenView()) {
      return combined;
    }
    for (Token tok : view.getTokens()) {
      ExposedAreaMetaData meta = exposedAreaMeta.get(tok.getExposedAreaGUID());
      if (meta != null) {
        combined.add(meta.getExposedAreaHistory());
      }
    }
    return combined;
  }

  /**
   * This is the Global Exposed Area (GEA) discussed so much on the dev-team mailing list. :)
   *
   * @return Area object representing exposed fog area visible to all tokens
   */
  public Area getExposedArea() {
    return exposedArea;
  }

  public double getUnitsPerCell() {
    return Math.max(unitsPerCell, 0);
  }

  public void setUnitsPerCell(double unitsPerCell) {
    this.unitsPerCell = unitsPerCell;
  }

  public AStarRoundingOptions getAStarRounding() {
    if (aStarRounding == null) {
      aStarRounding = AStarRoundingOptions.NONE;
    }

    return aStarRounding;
  }

  public void setAStarRounding(AStarRoundingOptions aStarRounding) {
    this.aStarRounding = aStarRounding;
  }

  public int getLargestZOrder() {
    return tokenOrderedList.size() > 0
        ? tokenOrderedList.get(tokenOrderedList.size() - 1).getZOrder()
        : 0;
  }

  public int getSmallestZOrder() {
    return tokenOrderedList.size() > 0 ? tokenOrderedList.get(0).getZOrder() : 0;
  }

  /** Sort the tokens by their ZOrder */
  public void sortZOrder() {
    tokenOrderedList.sort(TOKEN_Z_ORDER_COMPARATOR);
  }

  ///////////////////////////////////////////////////////////////////////////
  // labels
  ///////////////////////////////////////////////////////////////////////////
  public void putLabel(Label label) {
    boolean newLabel = labels.containsKey(label.getId());
    labels.put(label.getId(), label);

    if (newLabel) {
      new MapToolEventBus().getMainEventBus().post(new LabelAdded(label));
    } else {
      new MapToolEventBus().getMainEventBus().post(new LabelChanged(label));
    }
  }

  public List<Label> getLabels() {
    return new ArrayList<Label>(this.labels.values());
  }

  public void removeLabel(GUID labelId) {
    Label label = labels.remove(labelId);
    if (label != null) {
      new MapToolEventBus().getMainEventBus().post(new LabelRemoved(label));
    }
  }

  ///////////////////////////////////////////////////////////////////////////
  // drawables
  ///////////////////////////////////////////////////////////////////////////

  public void addDrawable(DrawnElement drawnElement) {
    drawablesByLayer.get(drawnElement.getDrawable().getLayer()).add(drawnElement);
    new MapToolEventBus().getMainEventBus().post(new DrawableAdded(this, drawnElement));
  }

  public void updateDrawable(DrawnElement drawnElement, Pen pen) {
    final var elementList = drawablesByLayer.get(drawnElement.getDrawable().getLayer());
    for (DrawnElement de : elementList) {
      if (de.getDrawable().getId().equals(drawnElement.getDrawable().getId())) {
        de.setDrawable(drawnElement.getDrawable());
        de.setPen(new Pen(pen));
        break;
      }
    }
    new MapToolEventBus().getMainEventBus().post(new DrawableAdded(this, drawnElement));
  }

  public void addDrawableRear(DrawnElement drawnElement) {
    // Since the list is drawn in order
    // items that are drawn first are at the "back"
    drawablesByLayer.get(drawnElement.getDrawable().getLayer()).addFirst(drawnElement);
    new MapToolEventBus().getMainEventBus().post(new DrawableAdded(this, drawnElement));
  }

  public List<DrawnElement> getDrawnElements(Zone.Layer layer) {
    return Collections.unmodifiableList(drawablesByLayer.get(layer));
  }

  public void removeDrawable(GUID drawableId) {
    // Since we don't know anything about the drawable, look through all the layers
    // Do we need to remove it from the Undo manager as well? Probably. Perhaps some
    // UndoPerZone method that searches and deletes the drawable ID?
    for (var list : drawablesByLayer.values()) {
      removeDrawable(list, drawableId);
    }
  }

  private void removeDrawable(List<DrawnElement> drawableList, GUID drawableId) {
    ListIterator<DrawnElement> i = drawableList.listIterator();
    while (i.hasNext()) {
      DrawnElement drawable = i.next();
      if (drawable.getDrawable().getId().equals(drawableId)) {
        i.remove();
        new MapToolEventBus().getMainEventBus().post(new DrawableRemoved(this, drawable));
        return;
      }
      if (drawable.getDrawable() instanceof DrawablesGroup) {
        DrawablesGroup dg = (DrawablesGroup) drawable.getDrawable();
        removeDrawable(dg.getDrawableList(), drawableId);
      }
    }
  }

  public void clearDrawables(Layer layer) {
    final var original = drawablesByLayer.get(layer);
    final var copy = new ArrayList<>(original);
    original.clear();
    undo.clear(); // clears the *entire* undo queue, but finer grained control isn't available

    for (final var drawable : copy) {
      new MapToolEventBus().getMainEventBus().post(new DrawableRemoved(this, drawable));
    }
  }

  public void addDrawable(Pen pen, Drawable drawable) {
    undo.addDrawable(pen, drawable);
  }

  public boolean canUndo() {
    return undo.canUndo();
  }

  public void undoDrawable() {
    undo.undo();
  }

  public boolean canRedo() {
    return undo.canRedo();
  }

  public void redoDrawable() {
    undo.redo();
  }

  ///////////////////////////////////////////////////////////////////////////
  // tokens
  ///////////////////////////////////////////////////////////////////////////

  /**
   * Adds the specified Token to this zone, accounting for updating the ordered list of tokens as
   * well as firing the appropriate <code>ModelChangeEvent</code> (either <code>Event.TOKEN_ADDED
   * </code> or <code>Event.TOKEN_CHANGED</code>).
   *
   * @param token the Token to be added to this zone
   */
  public void putToken(Token token) {
    boolean newToken = !tokenMap.containsKey(token.getId());

    token.setZone(this);
    tokenMap.put(token.getId(), token);

    // LATER: optimize this
    tokenOrderedList.remove(token);
    tokenOrderedList.add(token);
    tokenOrderedList.sort(TOKEN_Z_ORDER_COMPARATOR);

    if (newToken) {
      new MapToolEventBus()
          .getMainEventBus()
          .post(new TokensAdded(this, Collections.singletonList(token)));
    } else {
      new MapToolEventBus()
          .getMainEventBus()
          .post(new TokensChanged(this, Collections.singletonList(token)));
    }
  }

  /**
   * Put the token, and also fires the token edited event.
   *
   * @param token the token that was edited
   */
  public void editToken(Token token) {
    putToken(token);
    new MapToolEventBus().getMainEventBus().post(new TokenEdited(this, token));
  }

  /**
   * Same as {@link #putToken(Token)} but optimizes map updates by accepting a list of Tokens. Note
   * that this method fires a single <code>ModelChangeEvent</code> using <code> Event.TOKEN_ADDED
   * </code> and passes the list of added tokens as a parameter. Ditto for <code>Event.TOKEN_CHANGED
   * </code>.
   *
   * <p>Not currently invoked by other code, but event handling changes for multiple tokens has been
   * made. Marked as deprecated to prevent use until the rest of the integration is completed.
   *
   * @param tokens List of Tokens to be added to this zone
   */
  @Deprecated
  public void putTokens(List<Token> tokens) {
    Collection<Token> values = tokenMap.values();

    List<Token> addedTokens = new LinkedList<Token>(tokens);
    addedTokens.removeAll(values);

    List<Token> changedTokens = new LinkedList<Token>(tokens);
    changedTokens.retainAll(values);

    for (Token t : tokens) {
      t.setZone(this);
      tokenMap.put(t.getId(), t);
    }
    tokenOrderedList.removeAll(tokens);
    tokenOrderedList.addAll(tokens);
    tokenOrderedList.sort(TOKEN_Z_ORDER_COMPARATOR);

    if (!addedTokens.isEmpty()) {
      new MapToolEventBus().getMainEventBus().post(new TokensAdded(this, addedTokens));
    }
    if (!changedTokens.isEmpty()) {
      new MapToolEventBus().getMainEventBus().post(new TokensChanged(this, changedTokens));
    }
  }

  /**
   * Removes a token, and fires Event.TOKEN_REMOVED.
   *
   * @param id the id of the token
   */
  public void removeToken(GUID id) {
    Token token = tokenMap.remove(id);
    if (token != null) {
      token.setZone(null);

      tokenOrderedList.remove(token);
      new MapToolEventBus()
          .getMainEventBus()
          .post(new TokensRemoved(this, Collections.singletonList(token)));
    }
  }

  /**
   * Removes multiple token, and fires Event.TOKEN_REMOVED once.
   *
   * @param ids the list of ids of the tokens
   */
  public void removeTokens(List<GUID> ids) {
    List<Token> removedTokens = new ArrayList<>();
    if (ids != null) {
      for (GUID id : ids) {
        Token token = tokenMap.remove(id);
        if (token != null) {
          token.setZone(null);

          tokenOrderedList.remove(token);
          removedTokens.add(token);
        }
      }
      if (!removedTokens.isEmpty()) {
        new MapToolEventBus().getMainEventBus().post(new TokensRemoved(this, removedTokens));
      }
    }
  }

  public Token getToken(GUID id) {
    return tokenMap.get(id);
  }

  /**
   * @param name the name of the token.
   * @return the first token with a given name. The name is matched case-insensitively.
   */
  public Token getTokenByName(String name) {
    for (Token token : getAllTokens()) {
      if (name.equalsIgnoreCase(token.getName())) {
        return token;
      }
    }
    return null;
  }

  /**
   * Looks for the given identifier as a token name, token GM name, or GUID, in that order.
   *
   * @param identifier the String identifier of the token
   * @return token that matches the identifier or <code>null</code>
   */
  public Token resolveToken(String identifier) {

    // try fast lookup first for an identifier that might be a GUID len=16
    if (!GUID.isNotGUID(identifier)) {
      try {
        return getToken(GUID.valueOf(identifier));
      } catch (Exception e) {
        // wasn't a GUID afterall, OK to ignore
      }
    }

    // look at (GM)name
    Token token = getTokenByName(identifier);
    if (token == null) {
      token = getTokenByGMName(identifier);
    }
    return token;
  }

  /**
   * @param name the GM name of the token.
   * @return the first token with a given GM name. The name is matched case-insensitively.
   */
  public Token getTokenByGMName(String name) {
    for (Token token : getAllTokens()) {
      if (StringUtil.isEmpty(token.getGMName())) {
        continue;
      }
      if (token.getGMName().equalsIgnoreCase(name)) {
        return token;
      }
    }
    return null;
  }

  public List<DrawnElement> getAllDrawnElements() {
    var list = new ArrayList<DrawnElement>();
    for (var deList : drawablesByLayer.values()) {
      list.addAll(deList);
    }
    return list;
  }

  public DrawnElement getDrawnElement(GUID id) {
    DrawnElement result = findDrawnElement(getAllDrawnElements(), id);
    return result;
  }

  private DrawnElement findDrawnElement(List<DrawnElement> list, GUID id) {
    for (DrawnElement de : list) {
      if (de.getDrawable().getId().equals(id)) {
        return de;
      }
      if (de.getDrawable() instanceof DrawablesGroup) {
        DrawnElement result =
            findDrawnElement(((DrawablesGroup) de.getDrawable()).getDrawableList(), id);
        if (result != null) {
          return result;
        }
      }
    }
    return null;
  }

  public int getTokenCount() {
    return tokenOrderedList.size();
  }

  public List<Token> getAllTokens() {
    return List.copyOf(tokenOrderedList);
  }

  public Set<MD5Key> getAllAssetIds() {
    Set<MD5Key> idSet = new HashSet<MD5Key>();

    // Zone
    if (getBackgroundPaint() instanceof DrawableTexturePaint) {
      idSet.add(((DrawableTexturePaint) getBackgroundPaint()).getAssetId());
    }
    idSet.add(getMapAssetId());
    if (getFogPaint() instanceof DrawableTexturePaint) {
      idSet.add(((DrawableTexturePaint) getFogPaint()).getAssetId());
    }

    // Tokens
    for (Token token : getAllTokens()) {
      idSet.addAll(token.getAllImageAssets());
    }

    // Painted textures
    for (DrawnElement drawn : getAllDrawnElements()) {
      DrawablePaint paint = drawn.getPen().getPaint();
      if (paint instanceof DrawableTexturePaint) {
        idSet.add(((DrawableTexturePaint) paint).getAssetId());
      }
      paint = drawn.getPen().getBackgroundPaint();
      if (paint instanceof DrawableTexturePaint) {
        idSet.add(((DrawableTexturePaint) paint).getAssetId());
      }
    }
    // It's easier to just remove null at the end than to do a is-null check on each asset
    idSet.remove(null);

    return idSet;
  }

  public List<Token> getTokensFiltered(Filter filter) {
    ArrayList<Token> copy = new ArrayList<Token>(getTokenCount());

    for (Token token : tokenOrderedList) {
      if (filter.matchToken(token)) {
        copy.add(token);
      }
    }
    return Collections.unmodifiableList(copy);
  }

  public List<Token> getTokensOnLayer(Layer layer) {
    return getTokensOnLayer(layer, true);
  }

  public List<Token> getTokensOnLayer(Layer layer, boolean getAlwaysVisible) {
    return getTokensFiltered(
        t -> t.getLayer() == layer && (getAlwaysVisible || !t.isAlwaysVisible()));
  }

  /**
   * Looks up tokens for all matching layers.
   *
   * <p>Rather than specifying a particular {@link net.rptools.maptool.model.Zone.Layer} constant,
   * this allows using layers based on their properties.
   *
   * @param layerFilter The predicate to match desired layers.
   * @return A list of all tokens for the given layers.
   */
  public List<Token> getTokensForLayers(Predicate<Layer> layerFilter) {
    return getTokensFiltered(t -> layerFilter.test(t.getLayer()));
  }

  public List<Token> getPlayerTokens() {
    return getTokensFiltered(t -> t.getType() == Token.Type.PC);
  }

  public List<Token> getFigureTokens() {
    return getTokensFiltered(t -> t.getShape() == Token.TokenShape.FIGURE);
  }

  public List<Token> getTokensAlwaysVisible() {
    return getTokensFiltered(Token::isAlwaysVisible);
  }

  public List<Token> getTokensWithTerrainModifiers() {
    return getTokensFiltered(
        t -> !t.getTerrainModifierOperation().equals(TerrainModifierOperation.NONE));
  }

  /**
   * This method is called when no tokens are selected and it determines which tokens FoW to show.
   * New buttons were added to select what type of tokens, by ownership, should be shown and driven
   * by the TokenSelection enum.
   *
   * @param p the player
   * @return the list of tokens
   * @author updated by Jamz
   * @since updated 1.4.1.0
   */
  public List<Token> getOwnedTokensWithSight(Player p) {
    return getTokensFiltered(
        t -> {
          if (tokenSelection == null) {
            tokenSelection = TokenSelection.ALL;
          }
          switch (tokenSelection) {
            case ALL: // Show FoW for ANY Token I own
              return t.getHasSight() && AppUtil.playerOwns(t);
            case NPC: // Show FoW for only NPC Tokens I own
              return t.getHasSight()
                  && t.getType() == Token.Type.NPC
                  && (t.isOwnedByAll() || AppUtil.playerOwns(t));
            case PC: // Show FoW for only PC Tokens I own
              return t.getHasSight()
                  && t.getType() == Token.Type.PC
                  && (t.isOwnedByAll() || AppUtil.playerOwns(t));
            case GM: // Show FoW for ANY Token the GM "username" explicitly owns OR has no
              // ownership
              return t.getHasSight() && AppUtil.gmOwns(t);
            default: // Show FoW for ANY Token I own
              return t.getHasSight() && AppUtil.playerOwns(t);
          }
        });
  }

  /**
   * @return list of PCs tokens with sight. For FogUtil.exposePCArea to skip sight test.
   */
  public List<Token> getPlayerTokensWithSight() {
    return getTokensFiltered(t -> t.getType() == Token.Type.PC && t.getHasSight());
  }

  /**
   * Jamz: Get a list of all tokens with sight that are either PC tokens or NPC Tokens "Owned by
   * All", or "Owned" by the current player; in theory, NPC tokens the Player control.
   *
   * @return the list of tokens with sight.
   */
  public List<Token> getTokensOwnedByAllWithSight() {
    return getTokensFiltered(
        t ->
            (t.getHasSight()
                && (t.getType() == Token.Type.PC && (t.isOwnedByAll() || AppUtil.playerOwns(t)))));
  }

  // Jamz: Get a list of all tokens with sight that are either PC tokens or NPC Tokens "Owned by
  // All",
  // or "Owned" by the current player; in theory, NPC tokens the Player control.
  public List<Token> getTokensOwnedByAllWithSight(Player p) {
    return getTokensFiltered(
        new Filter() {
          String playerId = MapTool.getPlayer().getName();

          public boolean matchToken(Token t) {
            return (t.getHasSight()
                && (t.getType() == Token.Type.PC || t.isOwnedByAll() || t.isOwner(playerId)));
          }
        });
  }

  public List<Token> getPlayerOwnedTokensWithSight(Player p) {
    return getTokensFiltered(
        t -> t.getType() == Token.Type.PC && t.getHasSight() && AppUtil.playerOwns(t));
  }

  public int findFreeNumber(String tokenBaseName, boolean checkDm) {
    if (tokenNumberCache == null) {
      tokenNumberCache = new HashMap<String, Integer>();
    }
    Integer _lastUsed = tokenNumberCache.get(tokenBaseName);

    int lastUsed;

    lastUsed = Objects.requireNonNullElse(_lastUsed, 0);
    boolean repeat;
    do {
      lastUsed++;
      repeat = false;
      if (checkDm) {
        Token token = getTokenByGMName(Integer.toString(lastUsed));
        if (token != null) {
          repeat = true;
        }
      }
      if (!repeat && tokenBaseName != null) {
        String name = tokenBaseName + " " + lastUsed;
        Token token = getTokenByName(name);
        if (token != null) {
          repeat = true;
        }
      }
    } while (repeat);
    tokenNumberCache.put(tokenBaseName, lastUsed);
    return lastUsed;
  }

  /** Interface for matchToken. */
  public static interface Filter {

    public boolean matchToken(Token t);
  }

  /** The TokenZOrderComparator used to order token lists. */
  public static final Comparator<Token> TOKEN_Z_ORDER_COMPARATOR = new TokenZOrderComparator();

  /** The class used to compare the Zorder of two tokens. */
  public static class TokenZOrderComparator implements Comparator<Token> {

    @Override
    public int compare(Token o1, Token o2) {
      int lval = o1.getZOrder();
      int rval = o2.getZOrder();

      if (lval == rval) {
        return o1.getId().compareTo(o2.getId());
      } else {
        return lval - rval;
      }
    }
  }

  /**
   * Replaces the static TOKEN_Z_ORDER_COMPARATOR comparator with instantiated version so that grid
   * is available and can access token footprint. Only used when Rendering just Figure Tokens.
   *
   * @return the token comparator.
   */
  public Comparator<Token> getFigureZOrderComparator() {
    return (o1, o2) -> {
      /*
       * It is an assumption of this comparator that all tokens are being sorted using isometric
       * logic.
       *
       * <p>Get the footprint (dependent on Grid) and find the centre of the footprint. If the
       * same, place tokens above objects. Otherwise use height to place the smallest in front. If
       * still equal use normal z order.
       */
      int v1 = getFigureZOrder(o1);
      int v2 = getFigureZOrder(o2);
      if ((v1 - v2) != 0) {
        return v1 - v2;
      }

      final var o1Layer = o1.getLayer();
      final var o2Layer = o2.getLayer();
      if (!o1Layer.isTokenLayer() && o2Layer.isTokenLayer()) {
        return -1;
      }
      if (!o2Layer.isTokenLayer() && o1Layer.isTokenLayer()) {
        return +1;
      }
      if (o1.getHeight() != o2.getHeight()) {
        // Larger tokens at the same position, go behind
        return o2.getHeight() - o1.getHeight();
      }
      int lval = o1.getZOrder();
      int rval = o2.getZOrder();

      if (lval == rval) {
        return o1.getId().compareTo(o2.getId());
      } else {
        return lval - rval;
      }
    };
  }

  /**
   * If set size return the footprint, otherwise return bounding box. Figure tokens are designed for
   * set sizes so we need to approximate free size tokens
   *
   * @param t the token to get center of.
   * @return the center of the footprint / bounding box.
   */
  private int getFigureZOrder(Token t) {

    Rectangle b1 =
        t.isSnapToScale()
            ? t.getFootprint(getGrid()).getBounds(getGrid())
            : t.getFootprintBounds(getZone());
    /*
     * This is an awful approximation of centre of token footprint. The bounding box (b1 & b2) are
     * usually centred on token x & y So token y + bounding y give you the bottom of the box Then
     * subtract portion of height to get the centre point of the base.
     */
    int bottom = (t.isSnapToScale() ? t.getY() + b1.y : b1.y) + b1.height;
    int centre = t.isSnapToScale() ? b1.height / 2 : b1.width / 4;
    return bottom - centre;
  }

  /**
   * @return this
   */
  private Zone getZone() {
    return this;
  }

  /**
   * @return Getter for initiativeList
   */
  public InitiativeList getInitiativeList() {
    return initiativeList;
  }

  /**
   * @param initiativeList Setter for the initiativeList
   */
  public void setInitiativeList(InitiativeList initiativeList) {
    this.initiativeList = initiativeList;
    new MapToolEventBus().getMainEventBus().post(new InitiativeListChanged(initiativeList));
  }

  public void optimize() {
    log.debug("Optimizing Map " + getName());
    collapseDrawables();
  }

  /**
   * Clear out any drawables that are hidden/erased. This is an optimization step that should only
   * happen when you can't undo your changes and re-expose a drawable, typically at load.
   */
  private void collapseDrawables() {
    for (var list : drawablesByLayer.values()) {
      collapseDrawableLayer(list);
    }
  }

  private void collapseDrawableLayer(List<DrawnElement> layer) {
    if (layer.isEmpty()) {
      return;
    }
    Area area = new Area();
    List<DrawnElement> list = new ArrayList<DrawnElement>(layer);
    Collections.reverse(list);
    int eraserCount = 0;
    for (ListIterator<DrawnElement> drawnIter = list.listIterator(); drawnIter.hasNext(); ) {
      DrawnElement drawn = drawnIter.next();
      // Are we covered ourselves ?
      Area drawnArea = drawn.getDrawable().getArea(this);
      if (drawnArea.isEmpty()) {
        continue;
      }
      // The following is over-zealous optimization. Lines (1-dimensional) should be kept.
      // (Does drawable cover area? If not, get rid of it.)
      // if (drawnArea.isEmpty()) {
      // drawnIter.remove();
      // continue;
      // }
      // if (GraphicsUtil.contains(area, drawnArea)) { // Too expensive
      if (area.contains(drawnArea.getBounds())) { // Not as accurate, but faster
        drawnIter.remove();
        continue;
      }
      // Are we possibly covering something up?
      if (drawn.getPen().isEraser() && (drawn.getPen().getBackgroundPaint() != null)) {
        area.add(drawnArea);
        eraserCount++;
        continue;
      }
    }
    // Now use the new list
    layer.clear();
    // If the number of elements is greater than the number of erasables, keep them all.
    if (list.size() > eraserCount) {
      layer.addAll(list);
      Collections.reverse(layer);
    }
  }

  ////
  // Backward compatibility
  @SuppressWarnings("ConstantConditions")
  protected Object readResolve() {
    if (tokenVisionDistance == 0) {
      // 1.3b19
      tokenVisionDistance = DEFAULT_TOKEN_VISION_DISTANCE;
    }

    if ("".equals(playerAlias) || name.equals(playerAlias)) {
      // Don't keep redundant player aliases around. The display name will default to the name if
      // no player alias is set.
      playerAlias = null;
    }

    grid.setZone(this);
    for (var token : tokenMap.values()) {
      token.setZone(this);
    }

    // 1.3b76 -> 1.3b77
    // adding the exposed area for Individual FOW
    if (exposedAreaMeta == null) {
      exposedAreaMeta = new HashMap<GUID, ExposedAreaMetaData>();
    }
    // 1.3b70 -> 1.3b71
    if (boardPosition == null) {
      boardPosition = new Point(0, 0);
    }

    // 1.3b47 -> 1.3b48
    if (visionType == null) {
      if (getTokensFiltered(Token::hasLightSources).size() > 0) {
        visionType = VisionType.NIGHT;
      } else if (topology != null && !topology.isEmpty()) {
        visionType = VisionType.DAY;

      } else {
        visionType = VisionType.OFF;
      }
    }
    if (lightingStyle == null) {
      lightingStyle = LightingStyle.OVERTOP;
    }
    // Look for the bizarre z-ordering disappearing trick
    boolean foundZero = false;
    boolean fixZOrder = false;
    for (Token token : tokenOrderedList) {
      if (token.getZOrder() == 0) {
        if (foundZero) {
          fixZOrder = true;
          break;
        }
        foundZero = true;
      }
    }
    if (fixZOrder) {
      int z = 0;
      for (Token token : tokenOrderedList) {
        token.setZOrder(z++);
      }
    }
    // Transient "undo" field added in 1.3.b88
    // This will be true; it's just in case we decide to make it persistent in the future
    if (undo == null) {
      undo = new UndoPerZone(this);
    }

    if (hillVbl == null) {
      hillVbl = new Area();
    }
    if (pitVbl == null) {
      pitVbl = new Area();
    }
    if (coverVbl == null) {
      coverVbl = new Area();
    }
    // Movement Blocking Layer
    if (topologyTerrain == null) {
      topologyTerrain = new Area();
    }

    if (aStarRounding == null) {
      aStarRounding = AStarRoundingOptions.NONE;
    }

    if (tokenSelection == null) {
      tokenSelection = TokenSelection.ALL;
    }

    if (showCoordinates == null) {
      showCoordinates = ShowCoordinates.SHOW_COORDS_TO_ALL;
    }

    if (drawables == null) {
      drawables = new LinkedList<>();
    }
    if (gmDrawables == null) {
      gmDrawables = new LinkedList<>();
    }
    if (objectDrawables == null) {
      objectDrawables = new LinkedList<>();
    }
    if (backgroundDrawables == null) {
      backgroundDrawables = new LinkedList<>();
    }
    drawablesByLayer = new EnumMap<>(Layer.class);
    drawablesByLayer.put(Layer.TOKEN, drawables);
    drawablesByLayer.put(Layer.GM, gmDrawables);
    drawablesByLayer.put(Layer.OBJECT, objectDrawables);
    drawablesByLayer.put(Layer.BACKGROUND, backgroundDrawables);

    if (walls == null) {
      walls = new WallTopology();
    }

    return this;
  }

  /**
   * @return the exposedAreaMeta.
   */
  public Map<GUID, ExposedAreaMetaData> getExposedAreaMetaData() {
    if (exposedAreaMeta == null) {
      exposedAreaMeta = new HashMap<GUID, ExposedAreaMetaData>();
    }
    return exposedAreaMeta;
  }

  /**
   * Find the area of this map which has been exposed to the given token GUID.
   *
   * @param tokenExposedAreaGUID token whose exposed area should be returned
   * @return area of fog cleared away for/by this token
   */
  public ExposedAreaMetaData getExposedAreaMetaData(GUID tokenExposedAreaGUID) {
    ExposedAreaMetaData meta = exposedAreaMeta.get(tokenExposedAreaGUID);
    if (meta != null) {
      return meta;
    }
    meta = new ExposedAreaMetaData();
    exposedAreaMeta.put(tokenExposedAreaGUID, meta);
    return meta;
  }

  /**
   * Put the ExposedAreaMetaData in the exposedAreaMeta map for a token
   *
   * @param tokenExposedAreaGUID the GUID of the token
   * @param meta the exposed metadata
   */
  public void setExposedAreaMetaData(GUID tokenExposedAreaGUID, ExposedAreaMetaData meta) {
    if (exposedAreaMeta == null) {
      exposedAreaMeta = new HashMap<GUID, ExposedAreaMetaData>();
    }
    exposedAreaMeta.put(tokenExposedAreaGUID, meta);
    new MapToolEventBus().getMainEventBus().post(new FogChanged(this));
  }

  /**
   * Lee: gets setting to expose fog normally or only at way points
   *
   * @return boolean for exposure method
   */
  public boolean getWaypointExposureToggle() {
    return exposeFogAtWaypoints;
  }

  /**
   * Lee: Tells fog utilities to expose fog normally or only at way points
   *
   * @param toggle toggle for exposure method
   */
  public void setWaypointExposureToggle(boolean toggle) {
    exposeFogAtWaypoints = toggle;
  }

  public static Zone fromDto(ZoneDto dto) {
    var zone = new Zone();
    zone.creationTime = dto.getCreationTime();
    zone.id = GUID.fromDto(dto.getId());
    zone.grid = Grid.fromDto(dto.getGrid());
    zone.grid.setZone(zone);
    zone.gridColor = dto.getGridColor();
    zone.imageScaleX = dto.getImageScaleX();
    zone.imageScaleY = dto.getImageScaleY();
    zone.tokenVisionDistance = dto.getTokenVisionDistance();
    zone.unitsPerCell = dto.getUnitsPerCell();
    zone.aStarRounding = AStarRoundingOptions.valueOf(dto.getAStarRounding().name());

    dto.getDrawablesMap()
        .forEach(
            (layerName, listDto) -> {
              var list = zone.drawablesByLayer.get(Layer.valueOf(layerName));
              listDto.getDrawnElementsList().stream().map(DrawnElement::fromDto).forEach(list::add);
            });

    dto.getLabelsList().stream()
        .map(d -> Label.fromDto(d))
        .forEach(l -> zone.labels.put(l.getId(), l));
    dto.getTokensList().stream()
        .map(t -> Token.fromDto(t))
        .forEach(
            t -> {
              t.setZone(zone);
              zone.tokenMap.put(t.getId(), t);
              zone.tokenOrderedList.add(t);
            });
    zone.tokenOrderedList.sort(TOKEN_Z_ORDER_COMPARATOR);
    dto.getExposedAreaMetaMap()
        .forEach(
            (id, area) ->
                zone.exposedAreaMeta.put(
                    GUID.valueOf(id), new ExposedAreaMetaData(Mapper.map(area))));
    zone.initiativeList = InitiativeList.fromDto(dto.getInitiative());
    zone.exposedArea = Mapper.map(dto.getExposedArea());
    zone.hasFog = dto.getHasFog();
    zone.fogPaint = DrawablePaint.fromDto(dto.getFogPaint());
    zone.topology = Mapper.map(dto.getTopology());
    zone.hillVbl = Mapper.map(dto.getHillVbl());
    zone.pitVbl = Mapper.map(dto.getPitVbl());
    zone.coverVbl = Mapper.map(dto.getCoverVbl());
    zone.topologyTerrain = Mapper.map(dto.getTopologyTerrain());
    zone.walls = WallTopology.fromDto(dto.getWalls());
    zone.backgroundPaint = DrawablePaint.fromDto(dto.getBackgroundPaint());
    zone.mapAsset = dto.hasMapAsset() ? new MD5Key(dto.getMapAsset().getValue()) : null;
    zone.boardPosition.x = dto.getBoardPosition().getX();
    zone.boardPosition.y = dto.getBoardPosition().getY();
    zone.name = dto.getName();
    zone.playerAlias = dto.hasPlayerAlias() ? dto.getPlayerAlias().getValue() : null;
    zone.isVisible = dto.getIsVisible();
    zone.visionType = VisionType.valueOf(dto.getVisionType().name());
    zone.lightingStyle = LightingStyle.valueOf(dto.getLightingStyle().name());
    zone.tokenSelection = TokenSelection.valueOf(dto.getTokenSelection().name());
    zone.showCoordinates = ShowCoordinates.valueOf(dto.getShowCoordinates().name());
    zone.height = dto.getHeight();
    zone.width = dto.getWidth();

    return zone;
  }

  public ZoneDto toDto() {
    var dto = ZoneDto.newBuilder();
    dto.setName(name);
    if (playerAlias != null) {
      dto.setPlayerAlias(StringValue.of(playerAlias));
    }
    dto.setCreationTime(creationTime);
    dto.setId(id.toDto());
    dto.setGrid(grid.toDto());
    dto.setGridColor(gridColor);
    dto.setImageScaleX(imageScaleX);
    dto.setImageScaleY(imageScaleY);
    dto.setTokenVisionDistance(tokenVisionDistance);
    dto.setUnitsPerCell(unitsPerCell);
    dto.setAStarRounding(ZoneDto.AStarRoundingOptionsDto.valueOf(aStarRounding.name()));

    drawablesByLayer.forEach(
        (layer, drawables) ->
            dto.putDrawables(
                layer.name(),
                DrawnElementListDto.newBuilder()
                    .addAllDrawnElements(drawables.stream().map(de -> de.toDto()).toList())
                    .build()));

    dto.addAllLabels(labels.values().stream().map(l -> l.toDto()).collect(Collectors.toList()));
    dto.addAllTokens(tokenMap.values().stream().map(t -> t.toDto()).collect(Collectors.toList()));
    exposedAreaMeta.forEach(
        (id, area) -> {
          if (id == null) {
            return;
          }
          dto.putExposedAreaMeta(id.toString(), Mapper.map(area.getExposedAreaHistory()));
        });
    dto.setInitiative(initiativeList.toDto());
    dto.setExposedArea(Mapper.map(exposedArea));
    dto.setHasFog(hasFog);
    dto.setTopology(Mapper.map(topology));
    if (fogPaint == null) { // Account for old campaigns without fog paint
      dto.setFogPaint(DEFAULT_FOG.toDto());
    } else {
      dto.setFogPaint(fogPaint.toDto());
    }
    dto.setHillVbl(Mapper.map(hillVbl));
    dto.setPitVbl(Mapper.map(pitVbl));
    dto.setCoverVbl(Mapper.map(coverVbl));
    dto.setTopologyTerrain(Mapper.map(topologyTerrain));
    dto.setWalls(walls.toDto());
    dto.setBackgroundPaint(backgroundPaint.toDto());
    if (mapAsset != null) {
      dto.setMapAsset(StringValue.of(mapAsset.toString()));
    }
    dto.setBoardPosition(Mapper.map(boardPosition));
    dto.setIsVisible(isVisible);
    dto.setVisionType(ZoneDto.VisionTypeDto.valueOf(visionType.name()));
    dto.setLightingStyle(ZoneDto.LightingStyleDto.valueOf(lightingStyle.name()));
    dto.setTokenSelection(ZoneDto.TokenSelectionDto.valueOf(tokenSelection.name()));
    dto.setShowCoordinates(ZoneDto.ShowCoordinatesDto.valueOf(showCoordinates.name()));
    dto.setHeight(height);
    dto.setWidth(width);
    return dto.build();
  }
}
