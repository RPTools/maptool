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
package net.rptools.maptool.client.ui.zone;

import com.google.common.collect.Lists;
import com.google.common.eventbus.Subscribe;
import java.awt.*;
import java.awt.geom.AffineTransform;
import java.awt.geom.Area;
import java.util.*;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.annotation.Nonnull;
import net.rptools.lib.CodeTimer;
import net.rptools.maptool.client.AppUtil;
import net.rptools.maptool.client.MapTool;
import net.rptools.maptool.client.ui.zone.Illumination.LumensLevel;
import net.rptools.maptool.client.ui.zone.IlluminationModel.ContributedLight;
import net.rptools.maptool.client.ui.zone.IlluminationModel.LightInfo;
import net.rptools.maptool.client.ui.zone.Illuminator.LitArea;
import net.rptools.maptool.client.ui.zone.vbl.NodedTopology;
import net.rptools.maptool.events.MapToolEventBus;
import net.rptools.maptool.model.*;
import net.rptools.maptool.model.player.Player;
import net.rptools.maptool.model.topology.VisibilityType;
import net.rptools.maptool.model.zones.FogChanged;
import net.rptools.maptool.model.zones.LightsChanged;
import net.rptools.maptool.model.zones.MaskTopologyChanged;
import net.rptools.maptool.model.zones.TokensAdded;
import net.rptools.maptool.model.zones.TokensChanged;
import net.rptools.maptool.model.zones.TokensRemoved;
import net.rptools.maptool.model.zones.WallTopologyChanged;
import net.rptools.maptool.model.zones.ZoneLightingChanged;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/** Responsible for calculating lights and vision. */
public class ZoneView {

  /**
   * Represents the important aspects of a sight for the purposes of calculating illumination.
   *
   * @param role Whether the illumination is valid for GM or player views, since they disagree which
   *     lights exist.
   * @param multiplier The sight multiplier to apply to lit areas.
   */
  private record IlluminationKey(Player.Role role, double multiplier) {}

  private static final Logger log = LogManager.getLogger(ZoneView.class);

  /** The zone of the ZoneView. */
  private final Zone zone;

  // VISION

  // region These fields track light sources and their illuminated areas.

  private record LightSourceMapKey(Player.Role role, LightSource.Type type) {}

  /**
   * Map light source type to all tokens with that type. Will always have entries for each light
   * type, so no need to check whether they exist.
   */
  private final Map<LightSourceMapKey, Set<GUID>> lightSourceMap = new HashMap<>();

  private Set<GUID> getLightSources(Player.Role role, LightSource.Type type) {
    return lightSourceMap.computeIfAbsent(
        new LightSourceMapKey(role, type), key -> new HashSet<>());
  }

  private void addLightSourceToken(Token token, Set<Player.Role> roles) {
    for (AttachedLightSource als : token.getLightSources()) {
      LightSource lightSource = als.resolve(token, MapTool.getCampaign());
      if (lightSource == null) {
        continue;
      }

      for (var role : roles) {
        getLightSources(role, lightSource.getType()).add(token.getId());
      }
    }
  }

  // endregion

  // region The fields cache information about tokens themselves. They do incorporate illumination
  // parameters, but only the token's sight determines them, so we only need to cache per-token and
  // not also per-IlluminationKey.

  /**
   * Personal lights and daylight for each token and illumination.
   *
   * <p>These are calculated for a given IlluminationKey derived from the token's sight, and are
   * incorporated into per-PlayerView results.
   */
  private final Map<GUID, List<ContributedLight>> contributedPersonalLightsByToken =
      new HashMap<>();

  /**
   * Map each token to the area they can see by themselves.
   *
   * <p>This vision only accounts for topology, and does not include any other limits on the token's
   * vision. The results can be intersected with lighting results to produce the area that can
   * actually be seen by a token in a given view.
   */
  private final Map<GUID, Area> tokenVisibleAreaCache = new HashMap<>();

  // endregion

  // region These fields cache information that is specific to certain illumination parameters. They
  //        only need to be flushed when something globally changes, such as light definitions.

  private final Map<IlluminationKey, IlluminationModel> illuminationModels = new HashMap<>();

  // endregion

  // region These fields cache information that is specific to the current PlayerView. They need to
  //        be flushed when something external changes that can affect vision (e.g., VBL, map vision
  //        settings, light definitions).

  /** Map each token to their current vision, depending on other lights. */
  private final Map<PlayerView, Map<GUID, Area>> tokenVisionCachePerView = new HashMap<>();

  /**
   * The illumination calculated for a view.
   *
   * <p>This includes personal lights and daylight in addition to normal lights.
   */
  private final Map<PlayerView, Illumination> illuminationsPerView = new HashMap<>();

  /**
   * Holds the visibility information for a {@link PlayerView}.
   *
   * <p>The {@link #visibleArea()} and {@link #exposedArea()} are the fundamental areas that
   * describe the view's visibility and fog of war. The {@link #clearArea()} and {@link
   * #softFogArea()} are derived from these based on the zone's configuration.
   *
   * <p>When {@link Zone#hasFog()} returns {@code false}, the {@link #exposedArea()} is meaningless.
   * In this case, the area will be empty and should not be used. Because {@link #clearArea()} and
   * {@link #softFogArea()} derive from {@link #exposedArea()}, these are also meaningless and will
   * be set to the empty area.
   *
   * <p>Because of the way Fog of War has to be rendered, {@link #softFogArea()} may not be very
   * intuitive. Keep this rendering logic in mind when thinking about these areas:
   *
   * <ol>
   *   <li>Start by assuming everything is covered in hard FoW.
   *   <li>Use {@link #softFogArea()} to carve out part of the hard FoW.
   *   <li>Use {@link #clearArea()} to carve out part of the soft FoW and hard Fow.
   * </ol>
   *
   * @param visibleArea The combined visible area of all tokens in the view.
   * @param exposedArea The combined exposed area of all tokens in the view.
   * @param softFogArea The area that is clear of hard FoW. Typically, the same as {@link
   *     #exposedArea()}, unless vision is off in which case it is empty.
   * @param clearArea The area that is clear of soft FoW and hard Fow. Typically, the intersection
   *     of {@link #visibleArea()} and {@link #exposedArea()}, unless vision if off in which case it
   *     is just {@link #exposedArea()}.
   */
  public record Visibility(
      @Nonnull Area visibleArea,
      @Nonnull Area exposedArea,
      @Nonnull Area softFogArea,
      @Nonnull Area clearArea) {

    /**
     * Creates a visibility record for when the zone does not have fog enabled.
     *
     * <p>The {@link #exposedArea()}, {@link #softFogArea()}, and {@link #clearArea()} will all be
     * set to empty areas.
     *
     * @param visibleArea The visible area for the view.
     * @return A visibility record that only contains the visible area.
     */
    public static @Nonnull Visibility withoutFog(@Nonnull Area visibleArea) {
      return new Visibility(visibleArea, new Area(), new Area(), new Area());
    }
  }

  /** Map the PlayerView to its visible area and exposed area. */
  private final Map<PlayerView, Visibility> visibilityMap = new HashMap<>();

  // endregion

  /** Caches the lights to be drawn for a each view. */
  private final Map<PlayerView, List<DrawableLight>> drawableLights = new HashMap<>();

  /** Holds the auras from lightSourceMap after they have been combined. */
  private final Map<PlayerView, List<DrawableLight>> drawableAuras = new HashMap<>();

  /** Cached version of the zone's topology which is fully noded. */
  private NodedTopology nodedTopology = null;

  /**
   * Construct ZoneView from zone. Build lightSourceMap, and add ZoneView to Zone as listener.
   *
   * @param zone the Zone to add.
   */
  public ZoneView(Zone zone) {
    this.zone = zone;

    updateLightSourcesFromTokens(zone.getAllTokens());

    new MapToolEventBus().getMainEventBus().register(this);
  }

  private @Nonnull Area calculateExposedArea(PlayerView view) {
    boolean combinedView =
        !isUsingVision()
            || MapTool.isPersonalServer()
            || !MapTool.getServerPolicy().isUseIndividualFOW()
            || view.isGMView();

    @Nonnull Area exposed;
    if (view.isUsingTokenView() || combinedView) {
      exposed = zone.getExposedArea(view);
    } else {
      // Not a token-specific view, but we are using Individual FoW. So we build up all the owned
      // tokens' exposed areas to build the soft FoW. Note that not all owned tokens may still
      // have sight (so weren't included in the PlayerView), but could still have previously
      // exposed areas.
      exposed = new Area();
      for (Token tok : zone.getTokensForLayers(Zone.Layer::supportsVision)) {
        if (!AppUtil.playerOwns(tok)) {
          continue;
        }
        ExposedAreaMetaData meta = zone.getExposedAreaMetaData(tok.getExposedAreaGUID());
        Area exposedArea = meta.getExposedAreaHistory();
        exposed.add(new Area(exposedArea));
      }
    }
    return exposed;
  }

  private @Nonnull Area calculateVisibleArea(PlayerView view) {
    final var visibleArea = new Area();
    getTokensForView(view).map(token -> this.getVisibleArea(token, view)).forEach(visibleArea::add);
    return visibleArea;
  }

  public @Nonnull Visibility getVisibility(PlayerView view) {
    return visibilityMap.computeIfAbsent(
        view,
        view2 -> {
          var timer = CodeTimer.get();
          var tokenCount = view.isUsingTokenView() ? view.getTokens().size() : 0;

          timer.start("ZoneView.getVisibility(%d tokens)-getVisibleArea", tokenCount);
          var visibleArea = calculateVisibleArea(view2);
          timer.stop("ZoneView.getVisibility(%d tokens)-getVisibleArea", tokenCount);

          if (!zone.hasFog()) {
            // Exposed and clear areas are meaningless when not using fog of war.
            return Visibility.withoutFog(visibleArea);
          }

          timer.start("ZoneView.getVisibility(%d tokens)-getExposedArea", tokenCount);
          var exposedArea = calculateExposedArea(view2);
          timer.stop("ZoneView.getVisibility(%d tokens)-getExposedArea", tokenCount);

          /*
           * Hard FOW is cleared by exposed areas. The exposed area itself has two regions: the
           * visible area (rendered clear) and the soft FOW area (rendered translucent). But if
           * vision is off, treat the entire exposed area as clear with no soft FOW.
           */

          timer.start("ZoneView.getVisibility(%d tokens)-getClearArea", tokenCount);
          Area softFogArea;
          Area clearArea;
          if (isUsingVision()) {
            softFogArea = exposedArea;
            clearArea = new Area(visibleArea);
            clearArea.intersect(softFogArea);
          } else {
            softFogArea = new Area();
            clearArea = exposedArea;
          }
          timer.stop("ZoneView.getVisibility(%d tokens)-getClearArea", tokenCount);

          return new Visibility(visibleArea, exposedArea, softFogArea, clearArea);
        });
  }

  /**
   * Get the vision status of the zone.
   *
   * @return true if the vision of the zone is not of type VisionType.OFF
   */
  public boolean isUsingVision() {
    return zone.getVisionType() != Zone.VisionType.OFF;
  }

  /**
   * Packages mask topology, including token masks, together with wall topology, adding nodes at any
   * intersection points.
   */
  private synchronized NodedTopology prepareNodedTopology() {
    if (nodedTopology == null) {
      var walls = zone.getWalls();
      var masks = zone.getMasks(EnumSet.allOf(Zone.TopologyType.class), null);
      nodedTopology = NodedTopology.prepare(walls, masks);
    }
    return nodedTopology;
  }

  private IlluminationModel getIlluminationModel(IlluminationKey illuminationKey) {
    final var illuminationModel =
        illuminationModels.computeIfAbsent(illuminationKey, key -> new IlluminationModel());
    // Make sure it's up-to-date.

    // We need to get all lights ordered by lumens. From there, we can do darkness subtraction and
    // build drawable lights for each, and then build a lumens map.
    final var lightSourceTokenGuids =
        getLightSources(illuminationKey.role(), LightSource.Type.NORMAL);
    final var lightSourceTokens =
        lightSourceTokenGuids.stream()
            .map(zone::getToken)
            .filter(Objects::nonNull)
            // No need to recalculate for tokens already contributing.
            .filter(token -> !illuminationModel.hasToken(token.getId()))
            .collect(Collectors.toUnmodifiableSet());

    // For each light source, extract all normal and darkness lights, adding them to the model.
    for (final var lightSourceToken : lightSourceTokens) {
      final var contributions = calculateLitAreas(lightSourceToken, illuminationKey.multiplier());
      illuminationModel.addToken(lightSourceToken.getId(), contributions);
    }

    return illuminationModel;
  }

  private List<ContributedLight> calculateLitAreas(Token lightSourceToken, double multiplier) {
    final var result = new ArrayList<ContributedLight>();

    for (final var attachedLightSource : lightSourceToken.getLightSources()) {
      LightSource lightSource =
          attachedLightSource.resolve(lightSourceToken, MapTool.getCampaign());
      if (lightSource == null) {
        continue;
      }

      final var perLightSourceResult =
          calculateLitAreaForLightSource(lightSourceToken, multiplier, lightSource);
      result.addAll(perLightSourceResult);
    }

    return result;
  }

  private List<ContributedLight> calculateLitAreaForLightSource(
      @Nonnull Token lightSourceToken, double multiplier, @Nonnull LightSource lightSource) {
    if (lightSource.getType() != LightSource.Type.NORMAL) {
      return Collections.emptyList();
    }

    final var p = FogUtil.calculateVisionCenter(lightSourceToken, zone);
    final var translateTransform = AffineTransform.getTranslateInstance(p.x, p.y);

    // Calculate exposed area
    final var lightSourceArea = lightSource.getArea(lightSourceToken, zone, multiplier);
    lightSourceArea.transform(translateTransform);

    Area lightSourceVisibleArea = lightSourceArea;

    if (!lightSource.isIgnoresVBL()) {
      lightSourceVisibleArea =
          FogUtil.calculateVisibility(
              VisibilityType.Light, p, lightSourceArea, prepareNodedTopology());
    }
    if (lightSourceVisibleArea.isEmpty()) {
      // Nothing illuminated for this source.
      return Collections.emptyList();
    }

    final var litAreas = new ArrayList<ContributedLight>();

    for (final var lightArea : lightSource.getLightAreas(lightSourceToken, zone, multiplier)) {
      var area = lightArea.area();
      var light = lightArea.light();

      area.transform(translateTransform);
      area.intersect(lightSourceVisibleArea);

      litAreas.add(
          new ContributedLight(
              new LitArea(light.getLumens(), area),
              new LightInfo(lightSource, light, lightSourceToken)));
    }

    // Magnification can cause different ranges for a single light source to overlap. This is not
    // fundamentally a problem, but does open the possibility that different ranges are rendered
    // overtop one another. So here we subtract any stronger ranges (higher lumens values) from
    // weaker ranges (lower lumens values).

    final var cummulativeStrongerArea = new Area();
    // The light source may have produced both light and darkness, so make sure darkness is treated
    // as stronger than light.
    litAreas.sort(
        (lhs, rhs) -> {
          final var lhsLumens = lhs.litArea().lumens();
          final var rhsLumens = rhs.litArea().lumens();
          final var comparison = Integer.compare(lhsLumens, rhsLumens);
          if (comparison == 0) {
            // Exactly equal.
            return 0;
          }

          final var absComparison = Integer.compare(Math.abs(lhsLumens), Math.abs(rhsLumens));
          if (absComparison != 0) {
            // Different magnitudes. Order large to small.
            return -absComparison;
          }

          // Same magnitude, different sign. Put light (positive) after darkness as it's weaker.
          return comparison;
        });
    for (final var litArea : litAreas) {
      // Update to not include any stronger areas.
      final var originalArea = new Area(litArea.litArea().area());
      litArea.litArea().area().subtract(cummulativeStrongerArea);
      cummulativeStrongerArea.add(originalArea);
    }

    return litAreas;
  }

  private Stream<Token> getTokensForView(PlayerView view) {
    final boolean isGMview = view.isGMView();
    final boolean checkOwnership =
        MapTool.getServerPolicy().isUseIndividualViews() || MapTool.isPersonalServer();
    List<Token> tokenList =
        view.isUsingTokenView()
            ? view.getTokens()
            : zone.getTokensFiltered(
                t ->
                    t.getLayer().supportsVision()
                        && t.getHasSight()
                        && (isGMview || t.isVisible()));

    return tokenList.stream()
        .filter(
            token -> {
              boolean weOwnIt = AppUtil.playerOwns(token);
              // Permission
              if (checkOwnership) {
                if (!weOwnIt) {
                  return false;
                }
              } else {
                // If we're viewing the map as a player and the token is not a PC, then skip it.
                if (!isGMview
                    && token.getType() != Token.Type.PC
                    && !AppUtil.ownedByOnePlayer(token)) {
                  return false;
                }
              }

              // player ownership permission
              if (token.isVisibleOnlyToOwner() && !weOwnIt) {
                return false;
              }

              return true;
            });
  }

  private ZoneView.IlluminationKey illuminationKeyFromView(PlayerView view) {
    // The maximum range is generally a good option for rendering.
    return new ZoneView.IlluminationKey(
        view.getRole(),
        view.isUsingTokenView()
            ? view.getTokens().stream()
                .filter(Token::getHasSight)
                .map(Token::getSightType)
                .map(sightName -> MapTool.getCampaign().getSightType(sightName))
                .filter(Objects::nonNull)
                .map(SightType::getMultiplier)
                .max(Double::compare)
                .orElse(1.0)
            : 1.0);
  }

  private Illumination getIllumination(IlluminationKey illuminationKey) {
    return getIlluminationModel(illuminationKey).getIllumination();
  }

  private @Nonnull ContributedLight createDaylightContribution(Area visibleArea) {
    return new ContributedLight(new Illuminator.LitArea(0, visibleArea), null);
  }

  /**
   * Add personal lights and daylight for a token, as well as any normal lights if the token is
   * temporary.
   *
   * @param token
   * @return All extra light contributions to be made for this token.
   */
  private @Nonnull List<ContributedLight> getPersonalTokenContributions(
      Player.Role role, Token token) {
    if (!token.getHasSight()) {
      return Collections.emptyList();
    }
    final var sight = MapTool.getCampaign().getSightType(token.getSightType());
    if (sight == null) {
      return Collections.emptyList();
    }

    var personalLights = contributedPersonalLightsByToken.get(token.getId());
    if (personalLights == null) {
      personalLights = new ArrayList<>();

      // Get the token's sight.
      final var tokenVisibleArea = getTokenVisibleArea(token);

      if (zone.getVisionType() != Zone.VisionType.NIGHT) {
        // Treat the entire visible area like a light source of minimal lumens.
        final var contributedLight = createDaylightContribution(tokenVisibleArea);
        personalLights.add(contributedLight);
      }

      if (token.hasLightSources()
          && !getLightSources(role, LightSource.Type.NORMAL).contains(token.getId())) {
        // This accounts for temporary tokens (such as during an Expose Last Path)
        personalLights.addAll(calculateLitAreas(token, sight.getMultiplier()));
      }

      if (sight.getPersonalLightSource() != null) {
        // Calculate the personal light area here.
        // Note that a personal light is affected by its own sight's magnification, but that's it.
        // Since each token is only aware of its own personal light, of course we don't want a
        // token's sight magnification to affect other personal lights.
        personalLights.addAll(
            calculateLitAreaForLightSource(
                token, sight.getMultiplier(), sight.getPersonalLightSource()));
      }

      contributedPersonalLightsByToken.put(
          token.getId(), Collections.unmodifiableList(personalLights));
    }

    return personalLights;
  }

  public Illumination getIllumination(PlayerView view) {
    var illumination = illuminationsPerView.get(view);
    if (illumination == null) {
      // Not yet calculated. Do so now.
      final var illuminationKey = illuminationKeyFromView(view);
      final var baseIllumination = getIllumination(illuminationKey);

      final var extraLights = new ArrayList<LitArea>();
      getTokensForView(view)
          .forEach(
              token -> {
                final var personalLights = getPersonalTokenContributions(view.getRole(), token);
                extraLights.addAll(Lists.transform(personalLights, ContributedLight::litArea));
              });

      illumination = baseIllumination.withExtraLights(extraLights);
      illuminationsPerView.put(view, illumination);
    }
    return illumination;
  }

  /**
   * Gets the areas dominated by each level of lumens.
   *
   * <p>The various levels have completely disjoint areas. If an area is covered by both strong and
   * weak lumens, only the strong lumens will be represented in the result.
   *
   * @param view
   * @return The various lumens levels, with any stronger lumens areas being subtracted from weaker
   *     lumens areas and ordered from strong to weak lumens.
   */
  public List<LumensLevel> getDisjointObscuredLumensLevels(PlayerView view) {
    final var illumination = getIllumination(view);
    return illumination.getDisjointObscuredLumensLevels();
  }

  /**
   * Get the area that is visible to a token itself, accounting only for topology.
   *
   * <p>The results are cached in {@link #tokenVisibleAreaCache}
   *
   * @param token The token to find the visible area for.
   * @return The visible area for the token.
   */
  private Area getTokenVisibleArea(@Nonnull Token token) {
    // Sanity
    if (!token.getHasSight()) {
      return new Area();
    }

    SightType sight = MapTool.getCampaign().getSightType(token.getSightType());
    // More sanity checks; maybe sight type removed from campaign after token set?
    if (sight == null) {
      return new Area();
    }

    // Combine the player visible area with the available light sources
    var tokenVisibleArea = tokenVisibleAreaCache.get(token.getId());

    if (tokenVisibleArea == null) {
      // Not cached yet.
      Point p = FogUtil.calculateVisionCenter(token, zone);
      Area visibleArea = sight.getVisionShape(token, zone);
      visibleArea.transform(AffineTransform.getTranslateInstance(p.x, p.y));
      tokenVisibleArea =
          FogUtil.calculateVisibility(VisibilityType.Sight, p, visibleArea, prepareNodedTopology());
      tokenVisibleAreaCache.put(token.getId(), tokenVisibleArea);
    }

    return new Area(tokenVisibleArea);
  }

  /**
   * Return the token visible area from tokenVisionCache. If null, create it.
   *
   * @param token the token to get the visible area of.
   * @return the visible area of a token, including the effect of other lights.
   */
  public Area getVisibleArea(@Nonnull Token token, PlayerView view) {
    // Cache ?
    Map<GUID, Area> tokenVisionCache =
        tokenVisionCachePerView.computeIfAbsent(view, v -> new HashMap<>());
    Area tokenVisibleArea = tokenVisionCache.get(token.getId());
    if (tokenVisibleArea != null) {
      return tokenVisibleArea;
    }

    // Not cached, so need to calculate the area.
    tokenVisibleArea = getTokenVisibleArea(token);

    // Very important that we don't use the general view, but only the view from the token's
    // perspective.
    final var singleTokenView = new PlayerView(view.getRole(), Collections.singletonList(token));
    final var illumination = getIllumination(singleTokenView);
    final var litArea = illumination.getLitArea();
    litArea.intersect(tokenVisibleArea);

    tokenVisionCache.put(token.getId(), litArea);

    return litArea;
  }

  /**
   * Get the lists of drawable auras.
   *
   * @return the list of drawable auras.
   */
  public List<DrawableLight> getDrawableAuras(PlayerView view) {
    return Collections.unmodifiableList(
        drawableAuras.computeIfAbsent(
            view,
            view2 -> {
              List<DrawableLight> lightList = new LinkedList<DrawableLight>();
              for (GUID lightSourceToken :
                  getLightSources(view2.getRole(), LightSource.Type.AURA)) {
                Token token = zone.getToken(lightSourceToken);
                if (token == null) {
                  continue;
                }
                if ((!token.isVisible()) && !view2.isGMView()) {
                  continue;
                }
                if (token.isVisibleOnlyToOwner() && !AppUtil.playerOwns(token)) {
                  continue;
                }
                boolean isOwner = token.isOwner(MapTool.getPlayer().getName());
                Point p = FogUtil.calculateVisionCenter(token, zone);

                for (AttachedLightSource als : token.getLightSources()) {
                  LightSource lightSource = als.resolve(token, MapTool.getCampaign());
                  if (lightSource == null) {
                    continue;
                  }
                  // Token can also have non-auras lights, we don't want those.
                  if (lightSource.getType() != LightSource.Type.AURA) {
                    continue;
                  }

                  Area lightSourceArea = lightSource.getArea(token, zone);
                  lightSourceArea.transform(AffineTransform.getTranslateInstance(p.x, p.y));
                  Area visibleArea = lightSourceArea;

                  if (!lightSource.isIgnoresVBL()) {
                    visibleArea =
                        FogUtil.calculateVisibility(
                            VisibilityType.Aura, p, lightSourceArea, prepareNodedTopology());
                  }

                  // This needs to be cached somehow
                  for (Light light : lightSource.getLightList()) {
                    // If there is no paint, it's a "bright aura" that just shows whatever is
                    // beneath it and doesn't need to be rendered.
                    if (light.getPaint() == null) {
                      continue;
                    }
                    if (light.isGM() && !view2.isGMView()) {
                      continue;
                    }
                    if (light.isOwnerOnly() && !isOwner && !view2.isGMView()) {
                      continue;
                    }

                    // Calculate the area covered by this particular range.
                    Area lightArea = lightSource.getArea(token, zone, light);
                    lightArea.transform(AffineTransform.getTranslateInstance(p.x, p.y));
                    lightArea.intersect(visibleArea);
                    lightList.add(
                        new DrawableLight(light.getPaint(), lightArea, light.getLumens()));
                  }
                }
              }
              return lightList;
            }));
  }

  public Collection<DrawableLight> getDrawableLights(PlayerView view) {
    return Collections.unmodifiableList(
        drawableLights.computeIfAbsent(
            view,
            view2 -> {
              final var lightingStyle = zone.getLightingStyle();

              final var illuminationKey = illuminationKeyFromView(view2);
              final var illuminationModel = getIlluminationModel(illuminationKey);

              final Stream<ContributedLight> contributions = illuminationModel.getContributions();
              final Stream<ContributedLight> personalContributions =
                  getTokensForView(view2)
                      .filter(token -> contributedPersonalLightsByToken.containsKey(token.getId()))
                      .map(token -> contributedPersonalLightsByToken.get(token.getId()))
                      .flatMap(Collection::stream);

              final var illumination = getIllumination(view2);
              return Stream.of(contributions, personalContributions)
                  .flatMap(Function.identity())
                  .filter(laud -> laud.lightInfo() != null)
                  .map(
                      (ContributedLight laud) -> {
                        var isDarkness = laud.litArea().lumens() < 0;
                        if (isDarkness && !view.isGMView()) {
                          // Non-GM players do not render the light aspect of darkness.
                          return null;
                        }

                        // Lights without a colour are "clear" and should not be rendered.
                        var paint = laud.lightInfo().light().getPaint();
                        if (paint == null) {
                          return null;
                        }

                        // Make sure each drawable light is restricted to the area it covers,
                        // accounting for darkness effects.
                        final var obscuredArea = new Area(laud.litArea().area());

                        final var lumensStrength = Math.abs(laud.litArea().lumens());
                        final var lumensLevel =
                            switch (lightingStyle) {
                              case ENVIRONMENTAL ->
                                  illumination.getObscuredLumensLevel(lumensStrength);
                              case OVERTOP ->
                                  illumination.getDisjointObscuredLumensLevel(lumensStrength);
                            };
                        // Should always be present based on construction, but just in case...
                        if (lumensLevel.isEmpty()) {
                          return null;
                        }

                        obscuredArea.intersect(
                            isDarkness
                                ? lumensLevel.get().darknessArea()
                                : lumensLevel.get().lightArea());
                        return new DrawableLight(paint, obscuredArea, laud.litArea().lumens());
                      })
                  .filter(Objects::nonNull)
                  .toList();
            }));
  }

  /**
   * Clear the vision caches (@link #tokenVisionCachePerView}, {@link #visibilityMap}), and
   * illumination caches ({@link #illuminationModels}.
   *
   * <p>Needs to be called whenever topology changes, fog is edited, or map vision settings are
   * changed. These are all external factors that directly affect vision and illumination. In the
   * future moves on, these situations should be handled by events instead, and the need for an
   * explicit flush should go away or at least be reduced.
   */
  public void flush() {
    // Recalculate everything.
    illuminationModels.clear();

    contributedPersonalLightsByToken.clear();
    tokenVisibleAreaCache.clear();

    tokenVisionCachePerView.clear();
    illuminationsPerView.clear();
    flushFog();

    flushLights();
  }

  public void flushFog() {
    visibilityMap.clear();
  }

  private void flushLights() {
    drawableLights.clear();
    drawableAuras.clear();
  }

  /**
   * Flush the ZoneView cache of the token. Remove token from {@link #tokenVisionCachePerView}, and
   * {@link #illuminationModels}. Can clear {@link #tokenVisionCachePerView}, and {@link
   * #visibilityMap} depending on the token.
   *
   * @param token the token to flush.
   */
  public void flush(Token token) {
    for (final var cache : tokenVisionCachePerView.values()) {
      cache.remove(token.getId());
    }
    tokenVisibleAreaCache.remove(token.getId());

    final var modelsWithToken =
        illuminationModels.values().stream()
            .filter(model -> model.hasToken(token.getId()))
            .toList();
    if (!modelsWithToken.isEmpty() || token.hasLightSources()) {
      modelsWithToken.forEach(model -> model.removeToken(token.getId()));
      contributedPersonalLightsByToken.remove(token.getId());
      tokenVisionCachePerView.clear();
      illuminationsPerView.clear();
      flushFog();
      drawableLights.clear();
    } else if (token.getHasSight()) {
      contributedPersonalLightsByToken.remove(token.getId());
      illuminationsPerView.clear();
      flushFog();
      drawableLights.clear();
    }

    // If the token had auras as well, we'll need to recompute them. This could be more precise
    // (i.e., only do the ones for this token) but that's more complicated than it's worth for now.
    final var tokenNowHasAuras = token.hasLightSourceType(LightSource.Type.AURA);
    for (var role : Player.Role.values()) {
      if (tokenNowHasAuras
          || getLightSources(role, LightSource.Type.AURA).contains(token.getId())) {
        drawableAuras.clear();
      }
    }
  }

  private void onTopologyChanged() {
    flush();
    nodedTopology = null;
  }

  @Subscribe
  private void onTopologyChanged(WallTopologyChanged event) {
    if (event.zone() != this.zone) {
      return;
    }
    onTopologyChanged();
  }

  @Subscribe
  private void onTopologyChanged(MaskTopologyChanged event) {
    if (event.zone() != this.zone) {
      return;
    }
    onTopologyChanged();
  }

  @Subscribe
  private void onLightsChanged(LightsChanged event) {
    if (event.zone() != this.zone) {
      return;
    }

    // Need to recalculated everything.
    flush();
  }

  @Subscribe
  private void onFogChanged(FogChanged event) {
    if (event.zone() != this.zone) {
      return;
    }

    flushFog();
  }

  @Subscribe
  private void onZoneLightingChanged(ZoneLightingChanged event) {
    if (event.zone() != this.zone) {
      return;
    }

    flushLights();
  }

  private boolean flushExistingTokens(List<Token> tokens) {
    boolean tokenChangedTopology = false;
    for (Token token : tokens) {
      if (token.hasAnyMaskTopology()) {
        tokenChangedTopology = true;
      }
      flush(token);
    }
    return tokenChangedTopology;
  }

  @Subscribe
  private void onTokensAdded(TokensAdded event) {
    if (event.zone() != zone) {
      return;
    }

    processTokenAddChangeEvent(event.tokens());
  }

  @Subscribe
  private void onTokensRemoved(TokensRemoved event) {
    if (event.zone() != zone) {
      return;
    }

    // The tokens don't exist anymore, so they should not be considered light sources.
    boolean anyLightingChanges = false;
    for (var lightSet : lightSourceMap.values()) {
      for (var token : event.tokens()) {
        anyLightingChanges |= lightSet.remove(token.getId());
      }
    }

    if (anyLightingChanges) {
      flushLights();
    }

    if (event.tokens().stream().anyMatch(Token::hasAnyMaskTopology)) {
      flush();
      nodedTopology = null;
    }
  }

  @Subscribe
  private void onTokensChanged(TokensChanged event) {
    if (event.zone() != zone) {
      return;
    }

    flushExistingTokens(event.tokens());
    processTokenAddChangeEvent(event.tokens());
  }

  /**
   * Update {@link #lightSourceMap} with the light sources of the tokens, and clear {@link
   * #visibilityMap} if one of the tokens has sight.
   *
   * @param tokens the list of tokens
   */
  private void processTokenAddChangeEvent(List<Token> tokens) {
    updateLightSourcesFromTokens(tokens);

    if (tokens.stream().anyMatch(Token::getHasSight)) {
      flushFog();
    }

    if (tokens.stream().anyMatch(Token::hasAnyMaskTopology)) {
      flush();
      nodedTopology = null;
    }
  }

  private void updateLightSourcesFromTokens(Iterable<Token> tokens) {
    boolean anyLightingChanges = false;

    for (Token token : tokens) {
      // Temporarily remove the token. If it has light sources, it will be added back in below.
      for (var lightSet : lightSourceMap.values()) {
        anyLightingChanges |= lightSet.remove(token.getId());
      }
      anyLightingChanges |= token.hasLightSources();

      var includeForRoles = EnumSet.noneOf(Player.Role.class);
      if (MapTool.getPlayer().isGM()) {
        includeForRoles.add(Player.Role.GM);
      }
      if (token.isVisible()) {
        includeForRoles.add(Player.Role.PLAYER);
      }
      if (includeForRoles.isEmpty()) {
        continue;
      }

      addLightSourceToken(token, includeForRoles);
    }

    if (anyLightingChanges) {
      flushLights();
    }
  }
}
