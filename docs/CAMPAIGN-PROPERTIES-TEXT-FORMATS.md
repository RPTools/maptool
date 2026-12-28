# Campaign Properties Text formats

Open **Edit → Campaign Properties → Token Properties**, select a property type, and choose **Text**. The Text editor lists definitions for that type in order. Enter one definition per physical line. You can mix Simple and JSON rows in the same list. Blank lines are ignored. Names must be nonblank and unique in the selected type, ignoring case. A validation error keeps the draft available for correction.

## Simple format

```text
[modifier]Name [(Short Name)][:default value]
```

Square brackets mark optional parts. Use one modifier when writing a new definition.

| Modifier | Stat-Sheet audience |
| --- | --- |
| None | Nobody |
| `*` | Everyone |
| `@` | Owners and GMs |
| `#` | GMs only |

The editor accepts legacy runs of adjacent modifiers and uses the last one. For example, `*@Health` has the same audience as `@Health`, and `@*Health` has the same audience as `*Health`. Modifiers affect the Stat-Sheet. In Edit Token, Simple definitions allow owners and GMs to view and edit the property.

The name and optional short name are trimmed of surrounding whitespace. Spaces inside a name are allowed. Macros refer to the full property name. The short name uses one pair of outer parentheses and can contain balanced pairs inside it, as in `Status (A (B))`. After that outer pair, the only permitted content is whitespace or the colon that begins the default.

The first colon outside the short name starts the default. Everything after it is kept as text, including spaces, later colons, and parentheses. This allows macro expressions in defaults. Leaving out the colon leaves the default unset. A colon at the end sets an empty string.

```text
Morale
*Defense (Def):10
@Status (A (B)):Ready
#GMNotes:Review after combat
*HitPoints (HP):{Endurance * 6}
EmptyDefault:
```

Simple has no comment, escape, or line continuation syntax. A leading `#` is a visibility modifier, and a literal `\n` stays as two characters. Use JSON when a name contains syntax characters that Simple would interpret, such as a leading `@` or a colon.

## JSON format

Begin with `!{` and put one JSON object on that line. Use the following keys. The editor writes the camelCase names, and it accepts the listed aliases on input.

| Key | Alias | Required | Value |
| --- | --- | --- | --- |
| `name` | | Yes | Nonblank string |
| `shortName` | `short_name` | No | Short label as a string or `null` |
| `displayName` | `display_name` | No | Display label as a string or `null` |
| `defaultValue` | `default_value` | No | Default as a string or `null` |
| `statSheetViewPermission` | `stat_sheet_view_permission` | Yes | Stat-Sheet permission string |
| `editorViewPermission` | `editor_view_permission` | Yes | Edit Token view permission string |
| `editorEditPermission` | `editor_edit_permission` | Yes | Edit Token edit permission string |

An omitted optional field or a JSON `null` leaves it unset. An explicit `""` is an empty string. Include the name and all three permission fields even if you want the same permissions as a Simple row. JSON supplies no defaults for those fields.

### Stat-Sheet permissions

| Value | Audience |
| --- | --- |
| `NONE` | Nobody |
| `GM` | GMs only |
| `OWNER` | GMs and token owners |
| `ALLIED` | GMs, token owners, and allies |
| `ALL` | Everyone |
| `OWNER_ONLY` | Token owners only |
| `ALLIED_ONLY` | Allies only |
| `OWNER_ALLIED_ONLY` | Token owners and allies only |
| `OPPONENT_ONLY` | Opponents only |

MapTool classifies a viewer as a GM, owner, ally, or opponent for these checks. An ally in this list is a viewer classified as an ally rather than an owner or GM.

### Edit Token permissions

| View | Edit | Effect |
| --- | --- | --- |
| `OWNER` | `OWNER` | Owners and GMs can view and edit. |
| `OWNER` | `GM` | Owners and GMs can view. Only GMs can edit. |
| `GM` | `GM` | Only GMs can view and edit. |

These are the supported pairs for newly authored definitions. A definition with an existing extended pair can keep it when editing the row under the same unambiguous name, ignoring case. For a rename to a different name, the name must be the only change, and the removed and added rows must match one-to-one without ambiguity. These rules allow older definitions to survive editing while preventing legacy pairs from being copied to new rows.

### Validation and escaping

The field names and permission strings are case sensitive. Use strict JSON with double quotes and one occurrence of each field. Unknown fields, duplicate fields (including using both spellings of one field), non-string values other than optional `null`, and trailing content are rejected. Write numeric-looking defaults as strings, such as `"10"`.

| Rejected input | Reason |
| --- | --- |
| `Status (Short:0` | Unmatched short-name parentheses |
| `Health` followed by `health:10` | Duplicate property name |
| `!{"name":"Journal"}` | Missing required permission fields |
| `!{'name':'Journal'}` | Single quotes are invalid JSON |
| `!{"name":"Journal","defaultValue":10,"statSheetViewPermission":"NONE","editorViewPermission":"OWNER","editorEditPermission":"OWNER"}` | Default value must be a string or `null` |
| `!{"name":"Journal","statSheetViewPermission":"allied","editorViewPermission":"OWNER","editorEditPermission":"OWNER"}` | Permission string must use exact capitalization |

Use standard JSON escapes, including `\"` for a quote, `\\` for a backslash, and `\n` or `\r\n` for a line break. The object still occupies one physical line.

This example mixes both formats and defines a two-line default for Journal.

```text
Morale
*Defense (Def):10
@Status (A (B)):Ready
#GMNotes:Review after combat
!{"name":"Journal", "displayName":"Field Journal", "defaultValue":"First line\nSecond line", "statSheetViewPermission":"ALLIED", "editorViewPermission":"OWNER", "editorEditPermission":"GM"}
```

### Automatic format selection

Configure a property in Table mode and switch to Text to see its generated definition. MapTool uses Simple when reading that row back would reproduce the full definition. It uses JSON for display names, extended Stat-Sheet permissions, editor pairs other than `OWNER` / `OWNER`, multiline values, and names or short names that Simple would interpret differently. A JSON row can appear in Simple when the editor regenerates Text if the definition can be represented without loss.

## Historical wiki examples

The RPTools wiki is useful background for property sets, macro defaults, and Stat-Sheets. Some examples describe older workflows and say `*` is required with `@` or `#`. In this Text editor, either `@` or `#` works alone. The current meaning of `@` includes GMs. The wiki's parenthesized short names and colon-delimited defaults remain useful. See [Introduction to Properties](https://wiki.rptools.info/index.php/Introduction_to_Properties) and [Token Property](https://wiki.rptools.info/index.php/Token_Property).

This reference documents the current Text editor. A future documentation update can adapt it for the RPTools wiki and add a link from Help once the published URL is confirmed.
