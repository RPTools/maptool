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
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import net.rptools.dicelib.expression.ExpressionParser;
import net.rptools.dicelib.expression.Result;
import net.rptools.lib.MD5Key;
import net.rptools.maptool.language.I18N;
import net.rptools.maptool.server.proto.LookupEntryDto;
import net.rptools.maptool.server.proto.LookupTableDto;
import net.rptools.maptool.util.ExpressionParserFactory;
import net.rptools.parser.ParserException;
import org.fife.ui.rsyntaxtextarea.SyntaxConstants;

public class LookupTable {

  private static final ExpressionParser expressionParser = new ExpressionParserFactory().create();

  private @Nonnull List<LookupEntry> entryList = new ArrayList<>();
  private @Nullable String name;
  private @Nullable String group;
  private @Nullable String defaultRoll;
  private @Nullable MD5Key tableImage;
  private @Nonnull Boolean visible = true;
  private @Nonnull Boolean allowLookup = true;
  // Flags a table as Pick Once, i.e. each entry can only be chosen once before the
  // table must be reset().
  private @Nonnull Boolean pickOnce = false;
  private @Nullable String metadata;
  private @Nullable String metadataType;

  public static final String NO_PICKS_LEFT = "NO_PICKS_LEFT";

  public LookupTable() {}

  public LookupTable(LookupTable table) {
    name = table.name;
    group = table.group;
    defaultRoll = table.defaultRoll;
    tableImage = table.tableImage;
    pickOnce = table.pickOnce;
    visible = table.visible;
    allowLookup = table.allowLookup;
    entryList.addAll(table.entryList);
    metadata = table.metadata;
    metadataType = table.metadataType;
  }

  public String getRoll() {
    return defaultRoll;
  }

  public void setRoll(@Nullable String roll) {
    defaultRoll = roll;
  }

  public void clearEntries() {
    entryList.clear();
  }

  public LookupEntry addEntry(int min, int max, String result, MD5Key imageId) {
    var newEntry = new LookupEntry(min, max, result, imageId);
    entryList.add(newEntry);
    return newEntry;
  }

  public String calculateRoll() {
    if (getPickOnce()) {
      var entryIndex = getRandomPickOnce();
      if (entryIndex < 0) {
        return NO_PICKS_LEFT;
      }
      return Integer.toString(entryIndex);
    } else {
      return getStandardDefaultRoll();
    }
  }

  public void setName(String name) {
    this.name = name;
  }

  public String getName() {
    return name;
  }

  public void setGroup(@Nullable String group) {
    this.group = group;
  }

  public String getGroup() {
    return group == null ? "" : group;
  }

  public void setMetadata(@Nullable String metadata) {
    this.metadata = metadata;
  }

  public String getMetadata() {
    return metadata == null ? "" : metadata;
  }

  public void setMetadataType(@Nullable String metadataType) {
    this.metadataType = metadataType;
  }

  public @Nullable String getMetadataType() {
    return metadataType == null ? SyntaxConstants.SYNTAX_STYLE_NONE : metadataType;
  }

  /**
   * Finds the first entry that matches a given roll result.
   *
   * <p>This is useful for standard tables where each entry's range must be respected.
   *
   * @param rollResult The value to look up.
   * @return The first entry whose range includes {@code rollResult}, or {@code null} if there is
   *     none.
   */
  public @Nullable LookupEntry getEntryByRollResult(int rollResult) {
    // For now this is a linear scan. In the future hopefully we can use some kind of accelerated
    // search.
    for (var entry : entryList.reversed()) {
      if (entry.min <= rollResult && rollResult <= entry.max) {
        return entry;
      }
    }

    return null;
  }

  /**
   * Looks up an entry by its index in the list of entries.
   *
   * <p>This is useful for pick once tables where, unlike standard tables, the ranges are not used
   * to lookup entries.
   *
   * @param index The index of the entry to look up.
   * @return The entry at index {@code index}, or {@code null} if the index is out of bounds.
   */
  public @Nullable LookupEntry getEntryByIndex(int index) {
    if (index < 0 || index >= entryList.size()) {
      return null;
    }

    return entryList.get(index);
  }

  public boolean deleteEntry(LookupEntry entry) {
    return entryList.remove(entry);
  }

  /**
   * Accepts a string containing a valid dice expression or integer which is evaluated and then the
   * matching entry in the table is returned.
   *
   * @param roll A string containing a dice expression or integer.
   * @return A LookupEntry matching the roll.
   * @throws ParserException if roll can't be parsed as integer or die expression
   */
  public @Nullable LookupEntry getLookup(String roll) throws ParserException {
    return getPickOnce() ? getPickOnceLookup(roll) : getStandardLookup(roll);
  }

  private @Nullable LookupEntry getStandardLookup(@Nullable String roll) throws ParserException {
    if (roll == null) {
      roll = getStandardDefaultRoll();
    }

    int tableResult = 0;
    try {
      Result result = expressionParser.evaluate(roll);
      tableResult = Integer.parseInt(result.getValue().toString());

      tableResult = constrainRoll(tableResult);

      return getEntryByRollResult(tableResult);
    } catch (NumberFormatException nfe) {
      throw new ParserException("Error lookup up value: " + tableResult);
    }
  }

  private @Nonnull LookupEntry getPickOnceLookup(@Nullable String roll) throws ParserException {
    int entryIndex;
    try {
      entryIndex = roll == null ? getRandomPickOnce() : Integer.parseInt(roll);
    } catch (NumberFormatException nfe) {
      throw new ParserException("Expected integer value for pick once table: " + roll);
    }

    var entry = getEntryByIndex(entryIndex);
    if (entry == null) {
      return new LookupEntry(0, 0, NO_PICKS_LEFT, null);
    } else {
      entry.setPicked(true);
      return entry;
    }
  }

  private int constrainRoll(int val) {
    int minmin = Integer.MAX_VALUE;
    int maxmax = Integer.MIN_VALUE;

    for (LookupEntry entry : entryList) {
      if (entry.min < minmin) {
        minmin = entry.min;
      }
      if (entry.max > maxmax) {
        maxmax = entry.max;
      }
    }
    if (val > maxmax) {
      val = maxmax;
    }
    if (val < minmin) {
      val = minmin;
    }
    return val;
  }

  /**
   * Gets a random entry index, for use with pick once tables.
   *
   * @return A random entry index, or {@code -1} if there are no picks left.
   */
  private int getRandomPickOnce() {
    // For Pick Once tables this returns a random pick from those entries in the list that
    // have not been picked.
    List<LookupEntry> le = entryList;
    LookupEntry entry;
    int len = le.size();
    List<Integer> unpicked = new ArrayList<Integer>();
    for (int i = 0; i < len; i++) {
      entry = le.get(i);
      if (!entry.picked) {
        unpicked.add(i);
      }
    }
    if (unpicked.isEmpty()) {
      return -1;
    }

    var index = ThreadLocalRandom.current().nextInt(unpicked.size());
    return unpicked.get(index);
  }

  private String getStandardDefaultRoll() {
    if (defaultRoll != null && !defaultRoll.isEmpty()) {
      return defaultRoll;
    }

    if (entryList.isEmpty()) {
      return "";
    }

    var first = entryList.getFirst();
    int min = first.min;
    int max = first.max;
    for (LookupEntry entry : entryList.subList(1, entryList.size())) {
      min = Math.min(min, entry.min);
      max = Math.max(max, entry.max);
    }
    return "d" + (max - min + 1) + (min - 1 != 0 ? "+" + (min - 1) : "");
  }

  /** Sets the picked flag on each table entry to false. */
  public void resetPicks() {
    for (var entry : entryList) {
      entry.setPicked(false);
    }
  }

  /**
   * Get a List of the LookupEntrys for this table.
   *
   * @return List of LookupEntrys
   */
  public List<LookupEntry> getEntryList() {
    return Collections.unmodifiableList(entryList);
  }

  /**
   * Get the MD5Key (Asset ID) for the image that represents the table in the Tables Window.
   *
   * @return MD5Key
   */
  public @Nullable MD5Key getTableImage() {
    return tableImage;
  }

  /**
   * Set an image for the table to be displayed in the Tables Window.
   *
   * @param tableImage The MD5Key (Asset ID) for the image.
   */
  public void setTableImage(@Nullable MD5Key tableImage) {
    this.tableImage = tableImage;
  }

  /**
   * Gets whether a table is flagged as Pick Once or not.
   *
   * @return {@code true} if table is Pick Once
   */
  public boolean getPickOnce() {
    return pickOnce;
  }

  /**
   * Set whether a table as Pick Once (true/false). Automatically resets the pick once status of
   * entries.
   *
   * @param pickOnce - Boolean
   */
  public void setPickOnce(boolean pickOnce) {
    this.pickOnce = pickOnce;
    this.resetPicks();
  }

  /**
   * Get the number of picks left in a table.
   *
   * <p>Note that for non-PickOnce tables this will be a count of the entries.
   *
   * @return count of the entries in the table that have not been picked.
   */
  public int getPicksLeft() {
    int count = 0;
    for (LookupEntry entry : entryList) {
      if (!entry.picked) {
        count++;
      }
    }
    return count;
  }

  @Override
  public String toString() {
    StringBuilder builder = new StringBuilder();

    for (LookupEntry entry : entryList) {

      if (entry.min == entry.max) {
        builder.append(entry.min);
      } else {
        builder.append(entry.min).append("-").append(entry.max);
      }
      builder.append("=").append(entry.value).append("\n");
    }

    return builder.toString();
  }

  public static class LookupEntry {

    private int min;
    private int max;
    // For Pick Once tables each entry is flagged as picked (true) or not (false).
    private @Nonnull Boolean picked = false;
    private @Nullable String value;
    private @Nullable MD5Key imageId;

    /**
     * @deprecated here to prevent xstream from breaking b24-b25
     */
    @Deprecated private @Nullable String result;

    public LookupEntry(int min, int max, @Nullable String value, @Nullable MD5Key imageId) {
      this.min = min;
      this.max = max;
      this.value = value;
      this.imageId = imageId;
    }

    @SuppressWarnings("ConstantValue")
    private Object readResolve() {
      if (picked == null) {
        picked = false;
      }
      // Temporary fix to convert b24 to b25
      if (result != null) {
        value = result;
        result = null;
      }

      return this;
    }

    public @Nullable MD5Key getImageId() {
      return imageId;
    }

    public void setImageId(@Nullable MD5Key imageId) {
      this.imageId = imageId;
    }

    public void setPicked(boolean b) {
      picked = b;
    }

    public boolean getPicked() {
      return picked;
    }

    public int getMax() {
      return max;
    }

    public int getMin() {
      return min;
    }

    public @Nullable String getValue() {
      return value;
    }

    public void setValue(@Nullable String value) {
      this.value = value;
    }

    public static LookupEntry fromDto(LookupEntryDto dto) {
      var entry =
          new LookupEntry(
              dto.getMin(),
              dto.getMax(),
              dto.hasValue() ? dto.getValue().getValue() : null,
              dto.hasImageId() ? new MD5Key(dto.getImageId().getValue()) : null);
      entry.picked = dto.getPicked();
      return entry;
    }

    public LookupEntryDto toDto() {
      var dto = LookupEntryDto.newBuilder();
      dto.setMin(min);
      dto.setMax(max);
      dto.setPicked(picked);
      if (value != null) {
        dto.setValue(StringValue.of(value));
      }
      if (imageId != null) {
        dto.setImageId(StringValue.of(imageId.toString()));
      }
      return dto.build();
    }
  }

  public Set<MD5Key> getAllAssetIds() {

    Set<MD5Key> assetSet = new HashSet<>();
    if (getTableImage() != null) {
      assetSet.add(getTableImage());
    }
    for (LookupEntry entry : entryList) {
      if (entry.getImageId() != null) {
        assetSet.add(entry.getImageId());
      }
    }
    return assetSet;
  }

  /**
   * Retrieves the visible flag for the LookupTable.
   *
   * @return Boolean -- True indicates that the table will be visible to players. False indicates
   *     that the table will be hidden from players.
   */
  public boolean getVisible() {
    return visible;
  }

  /**
   * Sets the visible flag for the LookupTable.
   *
   * @param value(Boolean) -- True specifies that the table will be visible to players. False
   *     indicates that the table will be hidden from players.
   */
  public void setVisible(boolean value) {
    visible = value;
  }

  /**
   * Retrieves the allowLookup flag for the LookupTable.
   *
   * @return Boolean -- True indicates that players can call for values from this table. False
   *     indicates that players will be prevented from calling values from this table. GM's can
   *     ALWAYS perform lookups against a table.
   */
  public boolean getAllowLookup() {
    return allowLookup;
  }

  /**
   * Sets the allowLookup flag for the LookupTable.
   *
   * @param value(Boolean) -- True indicates that players can call for values from this table. False
   *     indicates that players will be prevented from calling values from this table. GM's can
   *     ALWAYS perform lookups against a table.
   */
  public void setAllowLookup(boolean value) {
    allowLookup = value;
  }

  @SuppressWarnings("ConstantValue")
  private Object readResolve() {
    if (visible == null) {
      visible = true;
    }
    if (pickOnce == null) {
      pickOnce = false;
    }
    if (allowLookup == null) {
      allowLookup = true;
    }
    if (entryList == null) {
      entryList = new ArrayList<>();
    }
    return this;
  }

  /**
   * Retrieves the number of table entries
   *
   * @return the number of tables entries
   */
  public int getEntryCount() {
    return entryList.size();
  }

  /**
   * Returns the number of entries that have an image assigned.
   *
   * @return count of entries with a non-null imageId
   */
  public long getEntryImageCount() {
    return entryList.stream().filter(entry -> entry.getImageId() != null).count();
  }

  /**
   * Returns the number of entries that have a value assigned.
   *
   * @return count of entries with a non-null value
   */
  public long getEntryValueCount() {
    return entryList.stream()
        .filter(entry -> entry.getValue() != null && !entry.getValue().isEmpty())
        .count();
  }

  /**
   * Returns if the table has any metadata or not.
   *
   * @return true/false
   */
  public boolean hasMetadata() {
    return metadata != null && !metadata.isBlank();
  }

  /**
   * Enum is a central list of supported table metadata types used for:
   *
   * <ul>
   *   <li>populating {@code EditLookupTablePanel}'s metadata type JComboBox
   *   <li>validating the metadata type in {@code LookupTableFunction setTableMetadataType()}
   */
  public enum SupportedMetadataType {
    NONE(SyntaxConstants.SYNTAX_STYLE_NONE),
    CSV(SyntaxConstants.SYNTAX_STYLE_CSV),
    HTML(SyntaxConstants.SYNTAX_STYLE_HTML),
    JSON(SyntaxConstants.SYNTAX_STYLE_JSON),
    MARKDOWN(SyntaxConstants.SYNTAX_STYLE_MARKDOWN),
    XML(SyntaxConstants.SYNTAX_STYLE_XML);

    private final String mimeType;

    SupportedMetadataType(String mimeType) {
      this.mimeType = mimeType;
    }

    public String getMimeType() {
      return mimeType;
    }

    public String getDisplayName() {
      return I18N.getText(mimeType);
    }

    @Override
    public String toString() {
      return mimeType;
    }

    /** Finds a matching enum by its exact MIME type string. */
    public static SupportedMetadataType fromMimeType(String mimeType) {
      if (mimeType == null) {
        return null;
      }
      String cleanedMimeType = mimeType.toLowerCase(Locale.ROOT).trim();
      for (SupportedMetadataType style : values()) {
        if (style.getMimeType().equals(cleanedMimeType)) {
          return style;
        }
      }
      return null;
    }

    /** Generates a comma-separated list of supported enum MIME types, useful for error feedback. */
    public static String getSupportedMimeTypeStringList() {
      StringJoiner joiner = new StringJoiner(", ");
      for (SupportedMetadataType type : values()) {
        joiner.add(type.getMimeType());
      }
      return joiner.toString();
    }
  }

  public static LookupTable fromDto(LookupTableDto dto) {
    var table = new LookupTable();
    table.name = dto.hasName() ? dto.getName().getValue() : null;
    table.group = dto.hasGroup() ? dto.getGroup().getValue() : null;
    table.entryList =
        dto.getEntriesList().stream().map(e -> LookupEntry.fromDto(e)).collect(Collectors.toList());
    table.defaultRoll = dto.hasDefaultRoll() ? dto.getDefaultRoll().getValue() : null;
    table.tableImage = dto.hasTableImage() ? new MD5Key(dto.getTableImage().getValue()) : null;
    table.setVisible(dto.getVisible());
    table.setAllowLookup(dto.getAllowLookup());
    table.setPickOnce(dto.getPickOnce());
    table.metadata = dto.hasMetadata() ? dto.getMetadata().getValue() : null;
    table.metadataType = dto.hasMetadataType() ? dto.getMetadataType().getValue() : null;
    return table;
  }

  public LookupTableDto toDto() {
    var dto = LookupTableDto.newBuilder();
    dto.addAllEntries(entryList.stream().map(e -> e.toDto()).collect(Collectors.toList()));
    if (name != null) {
      dto.setName(StringValue.of(name));
    }
    if (group != null) {
      dto.setGroup(StringValue.of(group));
    }
    if (defaultRoll != null) {
      dto.setDefaultRoll(StringValue.of(defaultRoll));
    }
    if (tableImage != null) {
      dto.setTableImage(StringValue.of(tableImage.toString()));
    }
    dto.setVisible(visible);
    dto.setAllowLookup(allowLookup);
    dto.setPickOnce(pickOnce);
    if (metadata != null) {
      dto.setName(StringValue.of(metadata));
    }
    if (metadataType != null) {
      dto.setName(StringValue.of(metadataType));
    }
    return dto.build();
  }
}
