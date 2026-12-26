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
package net.rptools.maptool.client.ui.campaignproperties;

import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import com.google.protobuf.InvalidProtocolBufferException;
import com.google.protobuf.util.JsonFormat;
import java.io.IOException;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import net.rptools.maptool.model.TokenProperty;
import net.rptools.maptool.model.TokenPropertyDefinitions;
import net.rptools.maptool.model.permissions.Permissions;
import net.rptools.maptool.server.proto.TokenPropertyDto;

final class TokenPropertyTextCodec {
  private static final String JSON_ROW = "!{";
  private static final JsonFormat.Printer JSON =
      JsonFormat.printer().omittingInsignificantWhitespace();
  private static final JsonFormat.Parser JSON_PARSER = JsonFormat.parser();

  record Diagnostic(int line, String messageKey, Object... arguments) {}

  record ParseResult(List<TokenProperty> properties, List<Diagnostic> errors) {}

  private record Row(TokenProperty property, Diagnostic error) {}

  private TokenPropertyTextCodec() {}

  static String format(List<TokenProperty> properties) {
    var text = new StringBuilder();
    for (TokenProperty property : properties) {
      String shorthand = formatShorthand(property);
      if (shorthand != null && canRoundTrip(shorthand, property)) {
        text.append(shorthand);
      } else {
        try {
          // The DTO name is required by the builder. A legacy missing name can be shown
          // as empty and left intact until the user edits the buffer.
          TokenProperty row = property;
          if (property.getName() == null) {
            row = new TokenProperty(property);
            row.setName("");
          }
          text.append('!').append(JSON.print(row.toDto()));
        } catch (InvalidProtocolBufferException e) {
          throw new IllegalStateException("Cannot format token property", e);
        }
      }
      text.append('\n');
    }
    return text.toString();
  }

  private static String formatShorthand(TokenProperty property) {
    String prefix =
        switch (property.getStatSheetViewPermission()) {
          case NONE -> "";
          case ALL -> "*";
          case OWNER -> "@";
          case GM -> "#";
          default -> null;
        };
    if (prefix == null || TokenPropertyDefinitions.isMissingName(property.getName())) {
      return null;
    }
    String shortName = property.getShortName();
    String defaultValue = property.getDefaultValue();
    return prefix
        + property.getName()
        + (shortName == null ? "" : " (" + shortName + ")")
        + (defaultValue == null ? "" : ":" + defaultValue);
  }

  private static boolean canRoundTrip(String line, TokenProperty property) {
    if (line.indexOf('\n') >= 0 || line.indexOf('\r') >= 0 || line.startsWith(JSON_ROW)) {
      return false;
    }
    TokenProperty result = parseShorthand(line, 1).property();
    return result != null
        && !TokenPropertyDefinitions.isMissingName(result.getName())
        && result.toDto().equals(property.toDto());
  }

  static ParseResult parse(String text) {
    return parse(text, List.of());
  }

  static ParseResult parse(String text, List<TokenProperty> existing) {
    var properties = new ArrayList<TokenProperty>();
    var lines = new ArrayList<Integer>();
    var errors = new ArrayList<Diagnostic>();
    String[] input = text.split("\\r\\n|\\r|\\n");
    for (int index = 0; index < input.length; index++) {
      String line = input[index].stripLeading();
      if (line.isBlank()) {
        continue;
      }
      int number = index + 1;
      Row row = line.startsWith(JSON_ROW) ? parseJson(line, number) : parseShorthand(line, number);
      if (row.error() != null) {
        errors.add(row.error());
      } else {
        properties.add(row.property());
        lines.add(number);
      }
    }
    var existingByName = new TreeMap<String, List<TokenProperty>>(String.CASE_INSENSITIVE_ORDER);
    for (var property : existing) {
      if (!TokenPropertyDefinitions.isMissingName(property.getName())) {
        existingByName.computeIfAbsent(property.getName(), name -> new ArrayList<>()).add(property);
      }
    }
    var parsedNames = new TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
    properties.forEach(property -> parsedNames.add(property.getName()));
    var removed =
        existingByName.entrySet().stream()
            .filter(entry -> !parsedNames.contains(entry.getKey()))
            .flatMap(entry -> entry.getValue().stream())
            .toList();
    var added = properties.stream().filter(p -> !existingByName.containsKey(p.getName())).toList();
    for (int row = 0; row < properties.size(); row++) {
      if (!hasSupportedEditorPermissions(properties.get(row), existingByName, removed, added)) {
        errors.add(new Diagnostic(lines.get(row), "campaignPropertiesText.error.editorPermission"));
      }
    }
    for (var problem : TokenPropertyDefinitions.validateNames(properties)) {
      int number = lines.get(problem.row());
      if (problem.firstRow() < 0) {
        errors.add(new Diagnostic(number, "campaignPropertiesText.error.name"));
      } else {
        errors.add(
            new Diagnostic(
                number,
                "campaignPropertiesText.error.duplicate",
                properties.get(problem.row()).getName(),
                lines.get(problem.firstRow())));
      }
    }
    errors.sort(Comparator.comparingInt(Diagnostic::line));
    return new ParseResult(errors.isEmpty() ? properties : List.of(), errors);
  }

  private static Row parseShorthand(String line, int number) {
    var property = new TokenProperty("");
    int start = 0;
    while (start < line.length()) {
      Permissions visibility =
          switch (line.charAt(start)) {
            case '*' -> Permissions.ALL;
            case '@' -> Permissions.OWNER;
            case '#' -> Permissions.GM;
            default -> null;
          };
      if (visibility == null) {
        break;
      }
      property.setStatSheetViewPermission(visibility);
      start++;
    }

    int open = -1;
    int close = -1;
    int depth = 0;
    int end = start;
    for (; end < line.length(); end++) {
      char ch = line.charAt(end);
      if (depth == 0 && ch == ':') {
        break;
      }
      if (ch == '(') {
        if (depth == 0) {
          if (open >= 0) {
            return shortNameError(number);
          }
          open = end;
        }
        depth++;
      } else if (ch == ')') {
        if (--depth < 0) {
          return shortNameError(number);
        }
        if (depth == 0) {
          close = end;
        }
      }
    }
    if (open >= 0) {
      if (depth != 0 || !line.substring(close + 1, end).isBlank()) {
        return shortNameError(number);
      }
      property.setShortName(line.substring(open + 1, close).strip());
    }
    property.setName(line.substring(start, open >= 0 ? open : end).strip());
    if (end < line.length()) {
      property.setDefaultValue(line.substring(end + 1));
    }
    return new Row(property, null);
  }

  private static Row shortNameError(int number) {
    return new Row(null, new Diagnostic(number, "campaignPropertiesText.error.shortName"));
  }

  private static Row parseJson(String line, int number) {
    var builder = TokenPropertyDto.newBuilder();
    String json = line.substring(1);
    try {
      if (!isStrictJsonRow(json)) {
        return new Row(null, new Diagnostic(number, "campaignPropertiesText.error.json"));
      }
      JSON_PARSER.merge(json, builder);
    } catch (IOException e) {
      return new Row(null, new Diagnostic(number, "campaignPropertiesText.error.json"));
    }
    var dto = builder.build();
    if (!isPermission(dto.getStatSheetViewPermission())
        || !isPermission(dto.getEditorViewPermission())
        || !isPermission(dto.getEditorEditPermission())) {
      return new Row(null, new Diagnostic(number, "campaignPropertiesText.error.permission"));
    }
    return new Row(TokenProperty.fromDto(dto), null);
  }

  private static boolean isStrictJsonRow(String json) throws IOException {
    // JsonFormat accepts lenient syntax and can discard repeated keys before validating the DTO.
    var descriptor = TokenPropertyDto.getDescriptor();
    var fieldsSeen = new HashSet<Integer>();
    try (var reader = new JsonReader(new StringReader(json))) {
      reader.setStrictness(Strictness.STRICT);
      reader.beginObject();
      while (reader.hasNext()) {
        String name = reader.nextName();
        var field = descriptor.findFieldByName(name);
        if (field == null) {
          field =
              descriptor.getFields().stream()
                  .filter(f -> f.getJsonName().equals(name))
                  .findFirst()
                  .orElse(null);
        }
        var value = reader.peek();
        if (field == null
            || !fieldsSeen.add(field.getNumber())
            || (value != JsonToken.STRING && value != JsonToken.NULL)) {
          return false;
        }
        reader.skipValue();
      }
      reader.endObject();
      return reader.peek() == JsonToken.END_DOCUMENT;
    }
  }

  private static boolean hasSupportedEditorPermissions(
      TokenProperty property,
      Map<String, List<TokenProperty>> existingByName,
      List<TokenProperty> removed,
      List<TokenProperty> added) {
    var view = property.getEditorViewPermission();
    var edit = property.getEditorEditPermission();
    if (TokenPropertyDefinitions.hasSupportedEditorPermissions(view, edit)) {
      return true;
    }
    var sameName = existingByName.get(property.getName());
    if (sameName != null) {
      return sameName.size() == 1
          && sameName.getFirst().getEditorViewPermission() == view
          && sameName.getFirst().getEditorEditPermission() == edit;
    }
    // Without row IDs, accept a rename only when the name is the sole change and the
    // old and new rows match one-to-one with an unambiguous original name.
    var definition = property.toDto().toBuilder().clearName().build();
    var originals = matchingDefinitions(removed, definition);
    return originals.size() == 1
        && existingByName.get(originals.getFirst().getName()).size() == 1
        && matchingDefinitions(added, definition).size() == 1;
  }

  private static List<TokenProperty> matchingDefinitions(
      List<TokenProperty> properties, TokenPropertyDto definition) {
    return properties.stream()
        .filter(property -> property.toDto().toBuilder().clearName().build().equals(definition))
        .toList();
  }

  private static boolean isPermission(String value) {
    try {
      Permissions.valueOf(value);
      return true;
    } catch (IllegalArgumentException e) {
      return false;
    }
  }
}
