# Shopping list

Implemented against `main / ed44b9f`, using the existing Compose navigation, local recipe catalogue and Room database.

## Behaviour

- Full recipe details offer **Add to shopping list** for all valid ingredient rows. Saved details use the saved snapshot. Browse, Ingredients and startup recommendation details share this action.
- Ingredients result cards offer **Add missing ingredients** for the current assessed result. Missing names are resolved against the same complete recipe snapshot to preserve amounts. Invalidated results cannot generate a list. No missing items means no write.
- The fourth bottom tab, **Shopping**, contains one persistent list, split into **To buy** and **Purchased**. Within each status, **Shared ingredients** comes first, followed by a separate section for each recipe and then **Manual items**. An ingredient used by two or more distinct recipe IDs appears only in the shared section. Duplicate rows within one recipe do not make it shared. Empty sections are omitted; ingredient/source order is retained within each section.
- Each section now has a full-width header with a leading accent stripe, an ingredient count and an expand/collapse arrow. Recipe headers use pale green; shared ingredients use a warm pale background and explain that amounts are combined. A 24 dp gap separates recipe sections; thin rules separate compact ingredient rows within a section. Tapping a header hides/shows its rows without changing the list or shared text. Collapse state is saved across Activity recreation and tab navigation, independently for To buy and Purchased.
- Ingredient names and **Needed** totals appear side by side, stacking at narrow widths or large font sizes. **Edit / details** opens the original source amounts and existing edit/removal actions. Long text wraps, and source actions wrap onto additional rows. Ingredients remain individual lazy-list items so long sections stay scrollable.
- Names merge only after whitespace normalization and case folding. Different varieties, synonyms and singular/plural forms remain separate. Manual entries with a name already on the list join that ingredient's requirements; manual-only ingredients appear in Manual items.
- **Needed** shows the sum of explicit, compatible amounts, using current edits. Whole numbers, decimals, fractions, mixed fractions and common Unicode fractions are supported. Common unit spellings normalize (for example, tablespoon/tbs/tbsp); kg and g sum in g, and litres and ml sum in ml. Other units remain separate: `200g + 300g + 1 cup` becomes `500 g + 1 cup`. Counts without units remain separate from weights/volumes. Fractions use exact arithmetic.
- Original amount text remains stored and visible in **Edit / details** with each recipe contribution. Unknown/blank quantities, ranges, annotations and variable-size packaging are retained as text rather than guessed or silently discarded. For example, `200g chopped`, `1 can` and `To taste` stay unchanged; no cup-to-gram or spoon-to-ml conversion is inferred. A single requirement displays its original/current text. Editing or deleting a requirement immediately recalculates the total and its section.
- Recipe requirements are identified by recipe ID, normalized original ingredient name and its occurrence within that recipe. Repeated additions do not duplicate rows or overwrite edits. Adding missing items followed by all ingredients fills only the gaps. Deleted requirements can be added again.
- Each group has one purchased checkbox. A new requirement or real edit resets the target group to To buy. Duplicate adds and unchanged edits preserve purchased state. Moving a requirement keeps the remaining old group's state.
- Manual additions and individual source requirements can be edited. Renaming regroups the requirement. Original recipe names/amounts remain available; edits affect only the shopping list.
- Remove individual requirements, remove a whole group, clear purchased groups or clear the entire list. Group/bulk removal requires confirmation.
- **Share list** opens the system Sharesheet with plain text for pending items only, using the same recipe/shared sections and totals, and including each source's amount. The user chooses the recipient. Cancellation leaves the list unchanged.
- An empty amount is displayed as **Amount not specified**. Ingredient matching expresses name availability, not sufficient quantities or dietary certification.

## Storage and failure handling

Room v3 adds `shopping_groups` and `shopping_entries`, with a foreign key and stable primary keys. Manual migration `2→3` and the existing `1→2` path preserve preferences and favorites. No destructive migration is enabled. The exported schema is checked in with the implementation.

Production uses `RoomShoppingListRepository`; fixed dependencies use a per-dependency in-memory repository. Both share the same pure change function. A small personal list is rewritten atomically inside a transaction; if very large lists become a real use case, replace this with row diffs. No new dependency, permission or model API is required.

The 2026-11-05 section/total revision is derived from the existing rows and uses the same Room v3 schema. Existing shopping data needs no migration or reset.

Read errors show a retry state, never an empty success. Writes report success only after commit. Non-editor failures offer explicit retry using the original operation; editor failures retain input. Duplicate submissions are blocked while saving and deduplicated in storage. A stale edit cannot recreate a deleted requirement. Activity recreation keeps the editor; committed data survives process loss.

## Verification

Offline JVM tests cover generation, strict grouping, ordering, original row identity, edited/purchased state, merging, deletion, sharing, stale Ingredients results, failed writes, duplicate requests and load recovery. Android tests cover real Room transactions and upgrades, full/missing generation, startup and saved detail snapshots, manual editing, recreation, sharing and list persistence. A separately parameterized process test verifies a different PID after force-stop.

Build command (JDK 17, from `app`):

```powershell
.\gradlew.bat --offline --max-workers=2 :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug
```

All five live-service test switches remained false. Evidence is kept in the ignored `app/app/build/reports/shopping-list` directory.

### Observed results — 2026-11-04

- Final offline build: JVM tests, Debug APK, Android test APK and Lint succeeded (`build-final.txt`). JVM: 339 discovered, 324 passed, 15 opt-in live tests skipped; no failures. The 10 shopping JVM tests passed.
- Lint: zero errors, five dependency-version warnings and two duplicate-dependency hints in the existing version catalogue.
- Final UI/storage/regression run selected 44 cases: 38 passed, two phase-only tests skipped, and four preference cases stopped because the invocation omitted their required screenshot `runId`. Rerunning the entire six-case PreferencesPersistenceUiTest with `runId=shopping-final` passed. Thus all 42 ordinary selected cases passed across the two runs; the initial interrupted invocation is retained in `ui-final.txt`, and the correction in `preferences-final.txt`.
- Coverage includes all four ordinary shopping UI cases, three shopping storage tests, the existing difficulty migration, favorites, preference persistence, recipe preview/image interactions, startup recommendations, Ingredients and two offline cooking-timer scenarios.
- Final manual-editor UI flow passed separately at phone font scale 2.0, phone landscape and tablet dimensions (`layout-*-final.txt`). Phone portrait is covered by the main run. The exported `shopping-*-final.png` screenshots were visually inspected. At large font scale, bottom labels use single-line ellipses while retaining full accessibility text.
- The separately parameterized force-stop probe verifies that a different process PID restores both requirements and purchased state. Its first/reopen receipts are separate from normal Activity recreation.
- Early UI failures from trying to find uncomposed lazy-list nodes were corrected in test navigation. Transient success notifications for local edits were removed after landscape interaction checks showed they could cover the next action; recipe additions still provide the View shortcut. These preliminary runs are not the final acceptance evidence.

No physical-device acceptance or actual delivery to a share recipient was performed. The Sharesheet was opened and cancelled in automation, with its outgoing intent/content also asserted. The independent emulator used port 5582 with a read-only AVD; it did not reuse a user's running app session.

### Section and total revision — 2026-11-05

- Based on `main / cec6012` (`Shopping`). Changed only derived grouping, quantity summaries, screen/share rendering, tests and this description. Room tables and stored raw contributions are unchanged.
- Offline JDK 17 build passed: JVM tests, Debug APK, Android test APK and Lint. 344 JVM cases were discovered: 329 passed, 15 live-service cases skipped, no failures. All 15 shopping tests passed. Lint retained the existing five dependency warnings and two hints, with no errors.
- On the independent read-only emulator at port 5582, all five ordinary shopping UI cases and all three storage cases passed. The separately parameterized force-stop probe was skipped in this revision's ordinary run; its prior run is recorded above. Activity recreation and database reopen were checked again.
- The new shared/recipe section flow also passed with 2x font, landscape and tablet dimensions. It checks totals before/after editing, recreation, purchased grouping, share exclusion and moving an ingredient back to its sole remaining recipe after source removal.
- Evidence: ignored `app/app/build/reports/shopping-sections/` contains `build.txt`, `ui-phone.txt`, the three layout test logs, four inspected screenshots and `verification-receipt.json`. Screenshots show the shared summary at the current scroll position; automated assertions additionally scroll through both recipe sections. No real service/model calls or physical-device acceptance were performed.

### Shopping layout revision — 2026-11-05

- Based on `main / 58971cc` (`Remove preview`). Production changes are limited to `ShoppingScreen.kt`; grouping, quantity arithmetic, ViewModel, sharing content and Room storage are unchanged. The screen now uses separator headers, compact rows and independently collapsible sections.
- Final offline JDK 17 build passed: 329 JVM cases passed and 15 opt-in live cases were skipped; Debug APK, Android test APK and Lint succeeded. Lint reports no errors, five dependency warnings, 49 unused-string warnings in the existing `values/strings.xml`, and two dependency hints.
- On an independent read-only Android 16 / API 36 emulator at port 5582, all seven ordinary shopping UI cases passed; the phase-only force-stop probe was skipped. Three focused cases also passed in each of phone landscape, 2x font and tablet layouts (nine additional successful executions). Coverage includes section counts and collapse state across recreation/tab navigation, unchanged data/share content while collapsed, totals after edits, purchased sections, and long text with reachable editing actions.
- Layouts: phone 1080x1920 at 420 dpi; landscape 1920x1080 at 420 dpi; large text uses the phone dimensions with font scale 2.0; tablet 2560x1600 at 320 dpi. Screenshots were inspected for group boundaries and text wrapping. A preliminary text-overflow assertion incorrectly counted unused cached paragraph width; final tests check actual line bounds, full text coverage, height and ellipsis instead.
- Final evidence is in ignored `app/app/build/reports/shopping-layout/`: `build-verified.txt`, `ui-*-verified.txt`, layout screenshots and `verification-receipt.json`. Real-service switches stayed off. No physical-device acceptance, new force-stop probe, Git commit or push was performed for this layout revision.

### User acceptance, one phase at a time

1. Install the Debug APK; add two recipes with a common ingredient and verify their separate sections plus the shared ingredient total. Expand the shared entry to review each recipe's amount. Repeat the addition and confirm no duplication. Stop here for the user's confirmation.
2. After phase 1 confirmation: generate missing ingredients from Ingredients, add/edit a manual requirement, mark purchased, then fully restart and verify persistence.
3. After phase 2 confirmation: review clear/cancel operations and share the pending list to a recipient chosen by the user.

The Git delivery includes source, migration schemas, tests and this document. Build outputs, screenshots and local verification receipts remain excluded from version control.
