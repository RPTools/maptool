# Campaign Properties regression reference

## Purpose and scope

This document turns the Campaign Properties manual acceptance checklist into a reusable set of expected behaviours and maps each scenario to demonstrated automated coverage. It covers the Token Properties editor and the surrounding Campaign Properties dialog, import/export, persistence, permissions, validation, and usability.

The owner-maintained Phase 1 UI acceptance checklist is a separate local artifact and is not required to use this reference. Its 22 initial entries and 7 owner-retest entries are represented by the 29 scenario groups below. Several groups contain multiple actions and checks, retained as steps within one scenario. This preserves the more than 50 manual checks represented by the sequence without inventing case boundaries. This reference does not mark owner checklist items complete.

Coverage labels describe the evidence in the current tests:

- **Automated**: the named test exercises the central expected result at the relevant model, codec, Swing workflow, or dialog level. It does not imply cross-platform visual acceptance.
- **Partially automated**: related behavior is tested, but a stated action, state transition, real file operation, or user-visible interaction is still missing.
- **Manual only**: no relevant automated test was found for the scenario’s central behavior.

“Verify” names an authoritative state or observation, not merely a screenshot. When a scenario includes actual UI interaction, confirm widget behaviour in MapTool even if a Swing test covers related logic. For future test generation, split a group into separate automated cases only when each has an independent expected result or failure mode; use the exact Given/When/Then/Verify in that group and assert the named authoritative state.

## Scenario inventory and traceability

### Property creation, editing, deletion, and ordering

#### S05 — Add shorthand properties and preserve order

- **Given:** A stock campaign’s Basic property type is open in Text.
- **When:** Append `Morale:0`, `@Corruption (Cor):0`, and `FactionReputation`, then switch to Table.
- **Then:** All three properties appear at the end in that order; Corruption has short name `Cor` and Owner stat-sheet visibility.
- **Verify:** Compare the Table rows and fields, then switch back and compare the text buffer.
- **Coverage:** **Partially automated** — `TokenPropertyTextCodecTest.readsShorthandInOrderWithOpaqueDefaults`, `CampaignPropertiesDialogTest.switchesViewsAndKeepsUnsavedEditsAcrossTypes`, and `CampaignPropertiesDialogTest.statSheetPermissionsRoundTripThroughTableTextAndCampaignDto` cover parsing/order, switching, and permissions separately. No one test performs this exact full scenario.

#### S06 — Edit, reorder, delete lines, and confirm empty-list deletion

- **Given:** A populated property type and a disposable property type are available.
- **When:** In Text, change a default, reorder and remove a line, switch views twice; then delete all lines and decline confirmation. Repeat on the disposable type and accept confirmation.
- **Then:** Edits remain in the draft across switches; declining keeps the buffer; accepting leaves the type selectable with an empty property list.
- **Verify:** Inspect the ordered draft after each switch and the selected type’s row count after each confirmation.
- **Coverage:** **Partially automated** — `CampaignPropertiesDialogTest.switchesViewsAndKeepsUnsavedEditsAcrossTypes` and `TokenPropertyTextCodecTest.readsShorthandInOrderWithOpaqueDefaults` cover draft/view and ordering aspects. Confirmation, delete-all, and Revert behaviour are not covered as a complete workflow.

#### S07 — Commit active cell and default-value popup edits before switching

- **Given:** Table mode is active with a property row.
- **When:** Type into an active cell and switch to Text without pressing Enter; repeat with the default-value popup, once accepting and once cancelling the popup.
- **Then:** A committed value appears in Text; a cancelled popup leaves the previous value.
- **Verify:** Compare the Table cell, Text definition, and unchanged value after popup cancellation.
- **Coverage:** **Partially automated** — `CampaignPropertiesDialogTest.switchesViewsAndKeepsUnsavedEditsAcrossTypes` covers committing an active name cell during a view switch. The default-value popup accept/cancel path and actual keyboard focus transition are not tested.

#### S08 — Preserve edits across property types and rich fields

The multiline Default popup loss is inherited from the shared inline Swing text field and is tracked as separate upstream work in [MapTool issue #6417](https://github.com/RPTools/maptool/issues/6417). The Campaign Properties feature does not change this behavior.

- **Given:** At least two property types are present.
- **When:** Edit both before OK; edit display name, newer stat-sheet permission, and a multiline default in Table; round-trip through Text.
- **Then:** Each type retains its own draft, and rich field values are unchanged after the round-trip.
- **Verify:** Compare each type’s ordered definitions and exact field values before applying; inspect the applied campaign afterward.
- **Coverage:** **Partially automated** — `CampaignPropertiesDialogTest.switchesViewsAndKeepsUnsavedEditsAcrossTypes`, `CampaignPropertiesDialogTest.statSheetPermissionsRoundTripThroughTableTextAndCampaignDto`, and `TokenPropertyTextCodecTest.formatsBasicAndRichDefinitionsLosslesslyAlongsideShorthand` cover separate pieces. The multi-type plus multiline-default workflow is not one tested path.

#### S16 — Existing Table row controls and editability

- **Given:** A populated property type is selected in Table mode.
- **When:** Use Add, inline Edit, Delete, Move Up, and Move Down; change player view/edit and stat-sheet controls; inspect Text mode.
- **Then:** Rows and order reflect the operations, permission values reflect the controls, and property-row buttons are disabled in Text mode.
- **Verify:** Inspect the resulting ordered definitions and mode-specific enabled states.
- **Coverage:** **Manual only** — current tests verify selected model and permission operations, but no test exercises this full set of Table buttons and mode-specific control states.

#### S29 — Player Editable checkbox redraw after Player Viewable is disabled

- **Given:** A row has Player Viewable and Player Editable selected.
- **When:** Turn off Player Viewable and commit the cell edit; then turn viewing back on.
- **Then:** Editable visibly clears immediately and remains off until explicitly selected again.
- **Verify:** Read the rendered checkbox after commit and inspect both permissions in Text or the resulting definition.
- **Coverage:** **Manual only** — the model invariant is covered by `TokenPropertyTextCodecTest.tableAndTextAgreeOnPlayerEditPermission`; immediate checkbox redraw in the rendered Table has no focused regression test.

### Property type management

#### S17 — Duplicate, add, rename, default, and stat-sheet settings

- **Given:** Basic and another type exist, with definitions/settings that can be compared.
- **When:** Duplicate the same type twice, edit one copy, then duplicate again; try Add and Rename with exact and case-only collisions; perform a normal rename and change default/stat-sheet settings.
- **Then:** Each duplicate has a unique type name and independent definitions; collisions are reported without changing the existing type; valid settings remain attached to the intended type.
- **Verify:** Select each type and compare its definitions, default marker, and stat-sheet choice.
- **Coverage:** **Partially automated** — `CampaignPropertiesWorkflowTest.repeatedDuplicationKeepsFirstCopiesEdits`, `CampaignPropertiesWorkflowTest.addAndRenameKeepExistingTypeWhenNameCollides`, `CampaignPropertiesDialogTest.duplicateOwnsItsDefinitions`, and `CampaignPropertiesDialogTest.duplicateNameShowsFeedbackAboveTableAndEscapeRestoresName` cover isolation and collision cases. Normal rename, default selection, and stat-sheet setting lifecycle are not covered together.

### Table/Text switching and unsaved work

#### S02 — Stock definitions round-trip between Table and Text

- **Given:** A stock campaign with Basic selected and Table as the initial view.
- **When:** Switch to Text and back.
- **Then:** Text shows compact JSON definitions; names, labels, defaults, permissions, and order match the initial Table.
- **Verify:** Compare definitions using `TokenPropertyDefinitions.sameDefinitions` semantics and inspect the Table after switching back.
- **Coverage:** **Partially automated** — `CampaignPropertiesDialogTest.switchesViewsAndKeepsUnsavedEditsAcrossTypes` exercises view switching and drafts; `TokenPropertyTextCodecTest.formatsBasicAndRichDefinitionsLosslesslyAlongsideShorthand` tests codec round-trips. No test compares all stock rows and all fields in one dialog workflow.

#### S04 — Keyboard navigation, text editing, undo, and cancellation

- **Given:** Campaign Properties is open and keyboard focus is in the property editor.
- **When:** Navigate and activate Table/Text, insert a newline with Enter, move focus with Tab/Shift+Tab, paste and undo, then use Escape or Cancel.
- **Then:** Keys have the documented editor/focus effects and cancellation leaves campaign definitions unchanged.
- **Verify:** Observe focus and text changes, then reopen the dialog and compare the authoritative campaign definitions.
- **Coverage:** **Manual only** — current Swing tests call component actions programmatically; they do not dispatch the complete real keyboard/focus sequence or verify platform clipboard behaviour.

#### S09 — Cancel discards unsaved property edits

- **Given:** A campaign with known definitions.
- **When:** Change a property in Table or Text and press Campaign Properties Cancel.
- **Then:** The campaign keeps its previous definitions.
- **Verify:** Reopen the dialog and compare the definitions with the pre-edit campaign state.
- **Coverage:** **Manual only** — tests prove invalid drafts and export cancellation do not apply changes, but no test covers the main dialog Cancel action followed by reopening and checking campaign state.

### Text parsing, serialization, and validation

#### S10 — Invalid definitions retain draft and identify offending lines

- **Given:** A property type is open in Text.
- **When:** Enter a case-only duplicate, unclosed short name, and malformed JSON; attempt Table switch, type switch, and OK.
- **Then:** Invalid input is rejected; the editor remains on the affected type, retains the full text, and reports line-specific errors with the first offending line selected.
- **Verify:** Inspect diagnostic line numbers, selection, retained buffer, and unchanged campaign definitions.
- **Coverage:** **Partially automated** — `TokenPropertyTextCodecTest.reportsLineNumbersAndRejectsWholeInvalidBatch`, `CampaignPropertiesDialogTest.invalidTextBlocksSwitchAndAcceptWithoutTouchingCampaign`, and `CampaignPropertiesDialogTest.invalidCellStaysActiveUntilCorrected` cover batch rejection, line numbers, draft preservation, and blocked switching. First-error caret/selection and the entire three-attempt sequence are not asserted together.

#### S11 — Invalid Text from another Campaign Properties tab

- **Given:** Invalid Text is pending while a different Campaign Properties tab is selected.
- **When:** Press the dialog’s OK button.
- **Then:** The dialog returns to Token Properties, retains the invalid buffer and diagnostics, and does not apply the definitions.
- **Verify:** Inspect selected tab, editor text/diagnostics, and campaign definitions.
- **Coverage:** **Partially automated** — `CampaignPropertiesDialogTest.invalidTextBlocksSwitchAndAcceptWithoutTouchingCampaign` checks the selected tab, retained text, and unchanged campaign property count. Check the visible diagnostics and focus in the running dialog.

#### S12 — Strict JSON syntax and duplicate fields

- **Given:** A valid `!{...}` definition format.
- **When:** Add trailing text, a second JSON value, single-quoted keys, duplicate JSON fields, or camelCase/snake_case aliases for the same permission.
- **Then:** Each row is rejected as invalid JSON and no partial batch is accepted.
- **Verify:** Assert empty parsed property results and a JSON diagnostic for each invalid source line.
- **Coverage:** **Automated** — `TokenPropertyTextCodecTest.rejectsNonstandardJsonAndDuplicateFieldNames` tests trailing content, multiple values, single quotes, duplicate names, and duplicate aliases.

#### S13 — Balanced nested shorthand short name

- **Given:** A property shorthand definition.
- **When:** Enter `@Status (A (B)):0` and switch between views.
- **Then:** The short name is `A (B)` and the definition is preserved.
- **Verify:** Assert parsed short name and formatted round-trip text; inspect Table after a view switch.
- **Coverage:** **Partially automated** — `TokenPropertyTextCodecTest.acceptsBalancedNestedShortNamesAndKeepsDefaultsOpaque` verifies the parsed nested short name and formatted output. Inspect the rendered Table after switching modes.

#### S15 — Recover from errors and revert or cancel invalid Table edits

- **Given:** A valid accepted draft.
- **When:** Correct invalid Text and switch; separately introduce invalid Text and Revert; in Table try blank and case-only duplicate names, then correct or Escape.
- **Then:** Corrected definitions switch successfully; Revert restores the last accepted draft; invalid names cannot be committed and Escape restores the accepted value.
- **Verify:** Compare editor value, diagnostics, switch state, and applied/campaign definition.
- **Coverage:** **Partially automated** — `CampaignPropertiesDialogTest.invalidCellStaysActiveUntilCorrected`, `CampaignPropertiesDialogTest.duplicateNameShowsFeedbackAboveTableAndEscapeRestoresName`, `TokenPropertyDefinitionsTest.namesAreRequiredAndComparedIgnoringCaseWithinTheList`, and codec diagnostic tests cover duplicate/blank name rejection and Escape recovery. Revert and all recovery paths in one scenario are not tested.

#### S25 — Duplicate Table name feedback, Enter/Tab, correction, and Escape

- **Given:** A populated Table with a property row and another existing property name.
- **When:** Rename the row to a case-insensitive duplicate using Enter and Tab; correct it; then try duplicate/blank values and Escape.
- **Then:** Duplicate feedback is visible above the grid, the original draft value is retained until corrected, valid correction can commit, and Escape closes the editor and clears feedback.
- **Verify:** Inspect error text/visibility, editor active state, final cell value, and property list.
- **Coverage:** **Partially automated** — `CampaignPropertiesDialogTest.duplicateNameShowsFeedbackAboveTableAndEscapeRestoresName` checks duplicate feedback and Escape; `invalidCellStaysActiveUntilCorrected` checks a corrected active cell. Actual Tab traversal and complete Enter/Tab sequence are not tested.

### Permission and visibility settings

#### S14 — Table/Text permission parity and legacy permission preservation

- **Given:** A normal new property and, separately, an existing legacy property with an editor permission combination not authorable by Table.
- **When:** Disable player viewing, try an invalid new JSON permission combination, and add another property or rename the legacy row in Text.
- **Then:** Player edit clears when viewing is turned off. Text preserves the legacy permission pair for an existing row and for an unambiguous rename that changes only its name. A copy, ambiguous match, or unrelated new definition cannot reuse that pair.
- **Verify:** Compare the exact editor permission fields and confirm rejected drafts produce an editor permission diagnostic.
- **Coverage:** **Automated** — `TokenPropertyTextCodecTest` covers Table/Text permission parity, supported and unsupported permission changes, unrelated edits, valid renames, case-only renames, case-insensitive ambiguity, and rejected permission transfers and copies.

#### S27 — Stat-Sheet dropdown permissions and round-trip

- **Given:** A GM editing a token property in Table.
- **When:** Select each of the nine Stat-Sheet options, switch to Text, add an unrelated property, and switch back. Export and reimport `.mtprops` and reopen the dialog.
- **Then:** Each option retains its exact permission value and the properties retain their order.
- **Verify:** Compare the selected option and the serialized permission before and after import.
- **Coverage:** **Partially automated** — `CampaignPropertiesDialogTest.statSheetPermissionsRoundTripThroughTableTextAndCampaignDto` checks the actual dropdown, a dirty Text round-trip, and DTO conversion for each value. File import and reopening remain manual.

#### S28 — Preserve extended Stat-Sheet permission in Text

- **Given:** A Text JSON property with `statSheetViewPermission` set to an extended permission such as ALLIED.
- **When:** Switch to Table, inspect the selected dropdown option, change another field, and return to Text.
- **Then:** Table displays Allies and Text retains `ALLIED`.
- **Verify:** Compare the displayed value and the stored permission.
- **Coverage:** **Partially automated** — `CampaignPropertiesDialogTest.statSheetPermissionsRoundTripThroughTableTextAndCampaignDto` verifies `ALLIED` through a dirty Text round-trip. Rendering and actual role-based stat-sheet visibility remain GUI checks.

The audience column reflects the default RPG GateKeeper, which classifies the player in order as GM, owner, ally, or opponent. The upstream enum description for `ALLIED` includes owners. At runtime, the owner access set omits `ALLIED`. [Permissions enum](../../src/main/java/net/rptools/maptool/model/permissions/Permissions.java) · [GateKeeper](../../src/main/java/net/rptools/maptool/model/permissions/GateKeeper.java)

| Dropdown | Stored value | Audience |
| --- | --- | --- |
| None | `NONE` | Nobody |
| GM | `GM` | GMs |
| Owner | `OWNER` | GMs and owners |
| Allies | `ALLIED` | GMs and allied non-owners |
| All | `ALL` | Everyone |
| Owner Only | `OWNER_ONLY` | Owners only |
| Allies Only | `ALLIED_ONLY` | Allied non-owners only |
| Owner and Allies Only | `OWNER_ALLIED_ONLY` | Owners and allied non-owners |
| Opponents | `OPPONENT_ONLY` | Opposing non-owners only |

### Import, export, and campaign persistence

#### S18 — Cancel export and decline import without losing drafts

- **Given:** A dirty property draft and, for overwrite confirmation, an existing target file.
- **When:** Cancel export at chooser and overwrite confirmation; try file and predefined import with dirty draft and decline the discard prompt.
- **Then:** No export overwrites/creates the target, import does not replace the pending draft, and main-dialog Cancel still discards it.
- **Verify:** Compare target bytes, pending editor content, campaign definitions, and dialog result.
- **Coverage:** **Partially automated** — `CampaignPropertiesWorkflowTest.cancellingExportPreservesDraftWithoutApplyingIt` checks chooser and overwrite cancellation. `CampaignPropertiesWorkflowTest.importProtectsOtherTabDraftsUntilAccepted` checks the other-tab pending change and acceptance/Cancel paths. Native chooser and modal interactions were checked separately in owner acceptance.

#### S19 — Preserve default type and stat-sheet settings when import is declined

- **Given:** Pending changes only to the default property type, or only to stat-sheet choice/location.
- **When:** Start an import and decline the discard prompt, using file and predefined routes where available.
- **Then:** The pending setting remains in the editable draft and campaign state is unchanged.
- **Verify:** Copy the draft to a snapshot and compare the setting and campaign DTO.
- **Coverage:** **Partially automated** — `CampaignPropertiesWorkflowTest.decliningImportPreservesPendingPanelMetadata` checks pending default type and stat-sheet metadata with a mocked file load. The predefined route and live chooser interactions are not exercised.

#### S20 — Partial `.mtprops` import preserves unrelated property types

- **Given:** A campaign with multiple property types and a partial import containing one type.
- **When:** Import from file or predefined properties and click OK.
- **Then:** Imported definitions are applied while unrelated types and campaign metadata remain.
- **Verify:** Compare all type names/definitions and relevant metadata after apply.
- **Coverage:** **Partially automated** — `CampaignPropertiesWorkflowTest.partialImportKeepsUnrelatedTypesAfterOk` checks both routes, unrelated types, pending edits, and OK with a mocked archive load. Archive reopening and actual file selection remain manual.

#### S21 — Invalid Lights validation blocks all mutation and export

- **Given:** A valid unsaved property edit and an invalid Lights definition such as `Torch: nope`.
- **When:** Try Campaign Properties OK and Export; correct the light distance and retry OK.
- **Then:** Invalid Lights blocks mutation/export while preserving drafts; corrected Lights allows the definitions to apply.
- **Verify:** Compare the campaign DTO before/after the failure, check export target absence, retained draft text, and successful retry.
- **Coverage:** **Partially automated** — `CampaignPropertiesWorkflowTest.invalidLightsLeaveValidDraftAndCampaignUntouched` exercises OK and Export, verifies unchanged campaign/no target/draft retention, and succeeds after correction. It does not save/reopen the campaign after the retry or exercise actual modal dismissal.

#### S22 — Campaign save/reopen and `.mtprops` round-trip

- **Given:** A mixed Table/Text draft with ordering, defaults, display names, permissions, and representative token/stat-sheet output.
- **When:** Apply, save a `.cmpgn`, close/reopen it, export `.mtprops`, and import into a fresh disposable campaign.
- **Then:** Definitions and representative output remain equivalent after each persistence boundary.
- **Verify:** Load the saved campaign and imported properties from disk and compare definitions, order, and representative outputs.
- **Coverage:** **Partially automated** — codec and DTO tests verify in-memory conversion. `CampaignPropertiesWorkflowTest.exportWritesDraftWithoutCommittingIt` writes a real `.mtprops` archive and inspects its `content.xml`. Complete archive reopening and disk-backed campaign save, close, and reopen remain manual.

#### S23 — Invalid Lights via OK retains both Text and Light drafts

- **Given:** Basic Text contains `LightGuard:9`; Light contains an invalid `Torch: nope` entry.
- **When:** Click the dialog OK button and dismiss errors; repeat using the keyboard default button; correct Lights and retry.
- **Then:** On failure the dialog remains open with both drafts; after correction it applies and reopening shows both changes.
- **Verify:** Inspect dialog result/open state, Text and Light buffers, then reopen and compare campaign definitions.
- **Coverage:** **Partially automated** — `CampaignPropertiesWorkflowTest.invalidLightsLeaveValidDraftAndCampaignUntouched` calls the default button and verifies no mutation and retained property draft, then retries successfully. It does not explicitly assert Light buffer retention after modal dismissal or perform the reopen step.

#### S24 — Invalid Lights export and later cancellation do not leak edits

- **Given:** An invalid Light draft plus a different unsaved property edit.
- **When:** Export and dismiss errors, attempt OK and dismiss errors, then Cancel Campaign Properties.
- **Then:** No file is created and neither unsaved edit reaches campaign state.
- **Verify:** Check file absence and reopen the dialog to compare campaign definitions.
- **Coverage:** **Partially automated** — `CampaignPropertiesWorkflowTest.invalidLightsLeaveValidDraftAndCampaignUntouched` verifies the failed Export path and no file, but not the subsequent main-dialog Cancel/reopen sequence.

### Window layout and usability

#### S01 — Initial Token Properties presentation

- **Given:** A fresh MapTool campaign and the Campaign Properties dialog.
- **When:** Open Edit → Campaign Properties → Token Properties.
- **Then:** Table is selected by default and the property-type list, default-type controls, stat-sheet settings, Help, and table controls are visible and usable.
- **Verify:** Inspect the running Swing dialog at normal display scaling.
- **Coverage:** **Manual only** — no test asserts initial selection and complete visible layout in a running application.

#### S03 — Resize, divider, scrolling, and diagnostics layout

- **Given:** The dialog contains long definitions and several diagnostics.
- **When:** Resize it, move the three-dot divider, and scroll both panes.
- **Then:** Editor, mode controls, diagnostics, and Revert remain reachable and usable. At the lower divider stop, Text retains at least three usable editor rows. If validation adds a diagnostic that makes the current divider position invalid, the divider moves up enough to show it; a valid selected position remains unchanged.
- **Verify:** Exercise the actual divider and scrollbars at owner display scaling.
- **Coverage:** **Partially automated** — `CampaignPropertiesDialogTest.textEditorAndDiagnosticFitAtDividerLimit` covers Text minimum height, diagnostic bounds, recovery, and Table divider limit. `CampaignPropertiesDialogTest.diagnosticAppearsAtCurrentDividerWithoutFurtherInteraction` uses the real dialog and FlatArcIJTheme, checks deferred diagnostic layout and the conditional divider limit, and verifies that a sufficient valid position stays unchanged. These tests position the divider programmatically; they do not automate mouse dragging. Owner-operated acceptance passed lower-stop diagnostic appearance, usable editor rows, preserved divider with sufficient space, recovery, and ordinary Table divider travel. Native scrolling and mouse interaction remain manual checks.

#### Table minimum visible row follow-up — Complete

- **Observation:** At the extreme divider position in Table mode, the owner saw column headers and a scrollbar but no usable property row.
- **Proposed requirement:** Keep at least one complete property row visible at the Table divider limit.
- **Origin:** Source comparison with upstream baseline `46de31dc7` found that the header-only lower stop follows the inherited Table and split-pane sizing. This localized correction is included in the Campaign Properties enhancement so Table and Text modes both retain a usable editing area.
- **Implementation:** When the Table card is active and contains properties, its content-derived minimum includes one actual property row, the installed header, scroll-pane and viewport-border insets, and an occupying horizontal scrollbar when required. Empty types retain their prior minimum. After an empty-to-populated transition or a mode switch, Swing applies the new active-card minimum and the divider moves only if its current position exceeds the new limit.
- **Coverage:** `CampaignPropertiesDialogTest.tableRetainsOneCompleteRowAtDividerLimit` checks row geometry at the divider limit, a taller row, and a required horizontal scrollbar. `CampaignPropertiesDialogTest.populatedTableFitsAfterEmptyTypeTransition` checks selecting a populated type and adding the first row at the lower stop, plus preservation of a valid divider position. `CampaignPropertiesDialogTest.switchingModesAppliesNewDividerLimitWithoutResizing` checks mode transitions and preservation of valid positions. These automated tests inspect geometry and transitions and do not automate mouse dragging. The baseline fixture did not reproduce the exact header-only appearance at its default row height. Owner acceptance T1–T4 passed, including populated Table selection and scrolling, both empty-to-populated transitions, both mode-switch directions at the lower stop, and mode switching with ample space. Mouse interaction was verified manually.
- **Status:** Complete. Larger-row and forced-horizontal-scrollbar checks passed in the focused automated suite. The accepted application includes the Table minimum implementation and regression tests.

#### S26 — Footer wraps without overlap at narrow widths

- **Given:** Campaign Properties is open at normal width.
- **When:** Narrow the window until footer actions wrap, then widen it.
- **Then:** Import/export controls remain separated from OK/Cancel, all remain reachable, and the footer returns to one row when wide.
- **Verify:** Check component bounds for containment and overlap, then operate each control at narrow and normal widths.
- **Coverage:** **Partially automated** — `CampaignPropertiesWorkflowTest.footerWrapsAtNarrowWidthsAndReturnsToOneRow` asserts containment, non-overlap, and one/two row state at wide/narrow/wide sizes. Mouse/keyboard reachability in the live UI remains a manual check.

#### Text format Help — Accepted at usable widths

- **Reference:** [Campaign Properties Text formats](../CAMPAIGN-PROPERTIES-TEXT-FORMATS.md) documents the current editor and is the basis for future RPTools Wiki publication. Publication and a link to that future page are deferred. The existing Wiki links provide background.
- **Automated coverage:** `expandableHelpContainsCopyableTextDefinitions` checks the existing Help toggle, verifies both link targets, and parses examples extracted from the displayed Help document. `expandedHelpKeepsPropertyEditorAndFooterUsable` checks the expanded layout in a displayable dialog. The existing S26 footer wrapping test remains in place. The focused run passed 71 tests with zero failures or skips.
- **Owner acceptance:** H1 passed for Help expansion, scrolling, and collapse in Table and Text at usable widths. H2 passed for copying both examples directly from Help, switching to Table, and returning to Text with the multiline Journal default preserved. H3 passed for activating both Wiki links and reaching the intended pages. The clipboard and browser checks were performed by the owner.

#### Narrow-width Campaign Properties clipping — Open upstream follow-up

- **Feature observation:** At small widths, the dialog can clip the Help button and content. After opening Help at a wider size and narrowing again, the outer horizontal scrollbar did not recover access to all controls. The footer remained usable in the observed cases.
- **Upstream comparison:** Owner testing on unmodified `46de31dc7` reproduced clipping with Help collapsed and loss of access to Help after opening it wide and narrowing again. The outer scrollbar could move the full frame in some states, but did not recover Help in the latter sequence. This establishes that the general clipping and reachability problem predates the enhancement. Exact comparative clipping thresholds and other sizing differences remain unmeasured.
- **Disposition:** Keep the narrow-width H1 failure open as a separate inherited layout follow-up. The accepted Help scope covers usable widths.

#### F1, R1, and R2 — Divider and active editor recovery

- **F1 — Duplicate rejection at the Table minimum:** On the final UAT build, the duplicate warning raised the lower pane's minimum and the divider stayed beyond the new limit, clipping the active row. The lower pane now checks the divider after layout and adjusts it only when it exceeds the current limit and both panes' minimums can fit. The owner retest passed: Enter showed the warning and moved the divider to leave one complete row visible. Escape restored `dexterity`.
- **R1 — Duplicate rejection in a scrolled Table:** A displayable regression reproduced a clipped active row even though the divider was within its limit. The rejected edit now scrolls into view when needed, provided the same edit is still active. The owner verified that the table scrolled, the divider stayed in place, and Escape restored the original name.
- **R2 — Resize recovery:** The owner verified that Table controls worked after restoring the dialog height. In Text mode, the malformed line and diagnostic survived resizing. Removing the line cleared the diagnostic and allowed switching to Table. R2 added coverage and required no production correction.
- **Automated coverage and limits:** Displayable Swing tests use programmatic editor actions and normal EDT layout to check warning visibility, row containment, Escape and correction, and recovery after resizing in both modes. A separate synthetic fixture imposes incompatible pane minimums to exercise the insufficient-space guard and subsequent recovery. The actual short-dialog test uses the outer viewport and does not reproduce that synthetic geometry. Native keyboard, scrollbar, divider, and window interaction were checked by the owner. The 81 focused tests passed with zero failures, errors, or skips. Compilation, form instrumentation, Spotless, and Git whitespace checks passed. The independent Astra review completed, with R3–R5 dispositions unchanged.
- **Deferred responsive layout observation:** At very short heights, the outer viewport can clip the visible content. This is outside the accepted interior divider and editor correction. The equivalent upstream resize sequence has not been tested, so its origin is unverified. Track broader dialog responsiveness separately.
- **Final owner acceptance:** F2 passed. Malformed Text showed a readable diagnostic and stayed highlighted in the draft. Correcting it returned to Table with the `dexterity` default of `17` intact. F3 passed. Reopening the saved disposable campaign restored `FinalUatJournal`, its default `Trail marker 47`, and Stat-Sheet permission **Allies**. F4 passed. Escape restored the cell's original name, and dialog Cancel discarded a separate pending Text edit. Conditional F5 was unnecessary.
- **Native Text drag-and-drop:** The owner selected the complete `Wisdom` definition, including its trailing LF, and dragged it above `Intelligence` in Text. Switching back to Table preserved the new order. This was an owner-operated check.

## Coverage summary

Counting each top-level acceptance checkbox as one scenario group (the individual action/check count is greater than 50):

| Classification | Count | Meaning |
| --- | ---: | --- |
| Automated | 2 | Core expected behavior is directly asserted by the named test(s). |
| Partially automated | 22 | Relevant logic is tested, but one or more actions, persistence boundaries, or UI observations remain untested. |
| Manual only | 5 | No relevant automated test was found for the central behavior. |
| **Total** | **29** | 22 initial checklist entries plus 7 owner retest entries. |

## Final integrated validation

The accepted application commit is `e854399f042ae94e013961ba33da8672648447f6`. The full Gradle build with rerun tasks and executable JAR packaging passed in 3 minutes 17 seconds using Eclipse Temurin 21. The reports recorded **3,790 passed, 15 unchanged baseline skips in `AddOnLibraryInitTest`, and zero failures or errors**.

All **81 Campaign Properties cases** passed with zero skips, including 30 dialog, 33 workflow, 16 Text codec, and 2 property definition cases. The displayable Swing regressions ran in a graphical environment and used programmatic interactions. Native owner observations are separate evidence.

## Manual retest reference

Use these checks when a later change affects the relevant behavior. Final owner acceptance of the agreed scope is complete.

- In a disposable campaign, verify the Table and Text views, all nine Stat-Sheet options and role-based visibility, native keyboard focus, modal dismissal, and layout at narrow and normal widths. Include the S11 tab return and diagnostics and the S13 nested short name after switching views.
- Exercise the file choosers and confirmation dialogs with pending edits. Check cancellation and successful acceptance in the running application.
- Export a complete `.mtprops` archive to disk, reopen it through Import in a fresh disposable campaign, apply with OK, and reopen Campaign Properties. Compare ordered definitions, defaults, permissions, and representative metadata. Check separately that partial import preserves an unrelated property type.
- Save a disposable campaign as `.cmpgn`, close and reopen it, then verify the saved definitions and representative token and stat-sheet output.

## Most important gaps and smallest useful tests

| Gap | Existing infrastructure and level | Authoritative result | Smallest useful addition |
| --- | --- | --- | --- |
| Real `.mtprops` archive round-trip | `CampaignPropertiesWorkflowTest` already runs dialog workflows on the EDT and uses `@TempDir`; `PersistenceUtil` owns archive read/write. Integration/file level. | Reloaded `CampaignProperties` definitions and metadata equal the expected ordered definitions; unrelated types survive partial import. | Add a disk-backed test that writes a real `.mtprops`, loads it through each supported route where feasible, applies it, then reloads/checks definitions. Keep chooser plumbing mocked only if the real archive read/write is still exercised. Avoid duplicating `partialImportKeepsUnrelatedTypesAfterOk`’s in-memory merge assertion. |
| Campaign save and reopen | `PersistenceUtil.saveCampaign` / `loadCampaign` are production persistence entry points; temporary-file tests are available. Integration level. | Reloaded campaign definitions, ordering, defaults, and permissions match the saved campaign. | Add one focused `PersistenceUtil` round-trip test for CampaignProperties, then a dialog-level application test only if the dialog commit path itself changes. |
| Actual import/export chooser and modal interactions | Existing workflow test mocks `JFileChooser` and `MapTool.confirm`; Swing EDT infrastructure already exists. Workflow/UI level. | File bytes/absence plus unchanged live campaign and retained dialog draft after cancellation/error. | Extend existing workflow test to cover dirty property text on both import routes and overwrite cancellation, asserting target bytes and campaign snapshot. Do not add general-purpose UI automation infrastructure. |
| Keyboard focus and active cell editor | Dialog tests run on EDT and can invoke Swing actions, but current tests use `postActionEvent`, direct action-map calls, or `doClick`, not native focus traversal. Swing UI level. | Actual focused component and committed/cancelled value after Enter, Tab, Shift+Tab, Escape, and switching mode. | Add a small EDT test using `JTable` editor action bindings for deterministic key semantics. Reserve one owner manual pass for native focus traversal/clipboard behavior because headless Swing may not reproduce OS window focus. |
| Divider dragging, diagnostics layout, and narrow live window | `CampaignPropertiesWorkflowTest.footerWrapsAtNarrowWidthsAndReturnsToOneRow` checks geometry without a display. UI/layout level. | No component bounds overlap/clipping; both panes remain reachable and divider movement changes usable pane sizes. | Add deterministic component-bound assertions for diagnostics and split pane if the component exposes stable bounds; retain manual screenshot validation at owner scaling. Avoid adding a new screenshot-testing framework for this dialog. |
| Initial layout and checkbox redraw | Existing dialog tests construct Swing components on EDT; permission model test exists. UI level. | Default Table selection and rendered checkbox state agrees with committed permission model. | Add small component tests for initial selected mode and the checkbox renderer/editor state after commit, without testing pixels. Manual smoke remains appropriate for visual presentation. |
| Save/Cancel lifecycle after rejected Light validation | `CampaignPropertiesWorkflowTest.invalidLightsLeaveValidDraftAndCampaignUntouched` covers validation failure and retry. Workflow level. | On failure campaign DTO and both editor drafts remain; on later Cancel campaign is unchanged; after corrected OK reopening reflects the commit. | Extend this existing test to assert Light draft retention and main-dialog Cancel/reopen. This avoids a second parallel validation harness. |

## Known historical regression cases

These cases were reported during the manual acceptance effort and have corresponding fixes or regression assertions in the current branch:

- **Strict JSON was previously lenient:** a definition could accept trailing content, nonstandard quoting, or duplicate fields. `TokenPropertyTextCodecTest.rejectsNonstandardJsonAndDuplicateFieldNames` now asserts rejection.
- **Table/Text permission rules differed:** new definitions could be accepted in one mode but not the other. The permission parity and legacy-preservation tests listed under S14 protect current behavior.
- **Nested shorthand parentheses were not parsed losslessly:** `@Status (A (B)):0` is protected by `acceptsBalancedNestedShortNamesAndKeepsDefaultsOpaque`.
- **Partial imports could discard unrelated property types:** `partialImportKeepsUnrelatedTypesAfterOk` protects merging for file and predefined routes, while a real archive test remains a gap.
- **Other-tab validation could mutate campaign state before later validation failed; invalid Lights on OK could close the dialog:** `invalidLightsLeaveValidDraftAndCampaignUntouched` checks campaign state, retained draft, and a successful retry. Actual modal dismissal and full cancellation lifecycle remain incompletely tested.
- **Repeated duplication and Add/Rename name collisions could overwrite or alias types:** `repeatedDuplicationKeepsFirstCopiesEdits`, `addAndRenameKeepExistingTypeWhenNameCollides`, and `duplicateOwnsItsDefinitions` cover those defects.
- **Import dirty-state checks omitted default type or stat-sheet metadata:** `decliningImportPreservesPendingPanelMetadata` covers these pending settings.
- **Duplicate Table names could leave the user without feedback; footer controls could overlap at narrow widths:** `duplicateNameShowsFeedbackAboveTableAndEscapeRestoresName` and `footerWrapsAtNarrowWidthsAndReturnsToOneRow` protect these paths.
- **Import and export could leak pending edits into the live campaign.** CP-01 expanded `partialImportKeepsUnrelatedTypesAfterOk` for both import routes with pending edits. `importProtectsOtherTabDraftsUntilAccepted` and `exportWritesDraftWithoutCommittingIt` compare live campaign DTOs around import or export, including cancellation and later OK. Export coverage includes successful archive and JSON writes and a failed JSON write. `archiveWriterReceivesIsolatedDefinitionsOverlaysAndLookupEntries` checks mutable-reference isolation.
- **Case-only property identity could misclassify a rename:** CP-02 added codec tests for case-only rename, unrelated permission transfer, permission changes, and case-insensitive ambiguity.
- **Chained type renames could assign tokens to an intermediate type:** CP-03 added `CampaignPropertiesWorkflowTest.assignsTokensToTheFinalDraftTypesAcrossZones`, covering single and chained renames, return to original, vacated-name reuse, case-only rename, temporary-name swaps, delete/reassign, partial import, and Cancel with real tokens across multiple zones.
- **The replacement checkboxes exposed only four Stat-Sheet values.** The upstream dropdown is restored, and `statSheetPermissionsRoundTripThroughTableTextAndCampaignDto` protects all nine options and their round-trip through Text. A real `.mtprops` round-trip remains a manual check.

## Relevant implementation and test references

- [TokenProperty model](../../src/main/java/net/rptools/maptool/model/TokenProperty.java) — permission fields and DTO conversion.
- [TokenPropertyDefinitions](../../src/main/java/net/rptools/maptool/model/TokenPropertyDefinitions.java) — case-insensitive name checks and definition equality.
- [Token Properties panel](../../src/main/java/net/rptools/maptool/client/ui/campaignproperties/TokenPropertiesManagementPanel.java) — property-type drafts, Table/Text switching, edit completion, and campaign copy.
- [Token Properties table model](../../src/main/java/net/rptools/maptool/client/ui/campaignproperties/TokenPropertiesTableModel.java) — editable fields and permission mapping.
- [Text codec](../../src/main/java/net/rptools/maptool/client/ui/campaignproperties/TokenPropertyTextCodec.java) — shorthand/JSON parse, format, and validation diagnostics.
- [Campaign Properties dialog](../../src/main/java/net/rptools/maptool/client/ui/campaignproperties/CampaignPropertiesDialog.java) — validation, import/export, and dialog commit path.
- [PersistenceUtil](../../src/main/java/net/rptools/maptool/util/PersistenceUtil.java) — campaign and `.mtprops` persistence entry points.
- [TokenPropertiesTest](../../src/test/java/net/rptools/maptool/model/TokenPropertiesTest.java) — model constructors, permissions, legacy conversion, DTO conversion, and token-property value evaluation. Its JSON evaluation tests are not tests of the Text editor’s strict definition parser.
- [TokenPropertyDefinitionsTest](../../src/test/java/net/rptools/maptool/model/TokenPropertyDefinitionsTest.java) — name validation and ordered definition equality.
- [TokenPropertyTextCodecTest](../../src/test/java/net/rptools/maptool/client/ui/campaignproperties/TokenPropertyTextCodecTest.java) — Text format, parser diagnostics, JSON strictness, shorthand nesting, and permission rules.
- [CampaignPropertiesDialogTest](../../src/test/java/net/rptools/maptool/client/ui/campaignproperties/CampaignPropertiesDialogTest.java) — EDT dialog/panel tests for switching, validation, duplicate feedback, stat-sheet mapping, reload, and type-copy isolation.
- [CampaignPropertiesWorkflowTest](../../src/test/java/net/rptools/maptool/client/ui/campaignproperties/CampaignPropertiesWorkflowTest.java) — EDT workflow tests for imports, Light validation, dirty metadata, export cancellation, layout bounds, and property-type collisions.

## Recommended validation by change area

Run focused checks proportional to the code touched. Add the full suite when a change spans multiple Campaign Properties tabs, serialization contracts, or shared persistence.

| Change | Recommended checks |
| --- | --- |
| `TokenProperty` or definition semantics | `TokenPropertiesTest`, `TokenPropertyDefinitionsTest`, and `TokenPropertyTextCodecTest`; add Campaign dialog tests if draft conversion or permissions change. |
| Campaign Properties UI or Table/Text workflow | `CampaignPropertiesDialogTest` and `CampaignPropertiesWorkflowTest`; add `TokenPropertyTextCodecTest` when parsing/formatting is affected. Manually check actual focus/layout when widgets or window sizing change. |
| Import/export behavior | `CampaignPropertiesWorkflowTest`, plus a real archive round-trip when changing archive encoding, merge, chooser, or cancellation behavior. |
| Campaign serialization | `PersistenceUtil` campaign save/load tests and DTO/model tests; include a disk-backed CampaignProperties round-trip. |
| Permission behavior | `TokenPropertiesTest`, `TokenPropertyTextCodecTest`, and `CampaignPropertiesDialogTest.statSheetPermissionsRoundTripThroughTableTextAndCampaignDto`; manually inspect UI presentation when permission controls/tooltips change. |
| Campaign synchronization | No dedicated coverage is established by this Campaign Properties inventory. Add/extend server/client synchronization tests around the authoritative campaign update message and verify a connected-client scenario when the wire behavior changes. Do not infer synchronization coverage from local dialog tests. |

Examples from the repository root:

```powershell
.\gradlew.bat test --tests "net.rptools.maptool.model.TokenPropertiesTest"
.\gradlew.bat test --tests "net.rptools.maptool.model.TokenPropertyDefinitionsTest"
.\gradlew.bat test --tests "net.rptools.maptool.client.ui.campaignproperties.TokenPropertyTextCodecTest"
.\gradlew.bat test --tests "net.rptools.maptool.client.ui.campaignproperties.CampaignPropertiesDialogTest"
.\gradlew.bat test --tests "net.rptools.maptool.client.ui.campaignproperties.CampaignPropertiesWorkflowTest"
```

For UI or persistence changes spanning multiple layers, run the relevant focused classes together. Run the repository’s full regression suite for broad changes or before a release contribution, rather than requiring it for every isolated model fix.

## Maintaining the expected behaviour

Manual acceptance establishes the expected user-visible result. If a development build differs from a documented **Then** result:

1. Reproduce the difference from the stated Given/When setup and record the exact build and steps.
2. Check whether the behaviour change was intended. If intended, update the expectation here and update/add the matching automated test.
3. If unintended, add the smallest test at the lowest layer that can reproduce the failure while checking the authoritative result identified under Verify; then correct the implementation and run that test.
4. Keep one manual check for effects a unit/workflow test cannot establish, such as native focus, modal interaction, visual clipping, or real campaign/archive files.

Do not add a UI automation framework solely to turn every visual acceptance step into a test. Extend the existing model, codec, EDT dialog, workflow, and persistence test infrastructure first.
