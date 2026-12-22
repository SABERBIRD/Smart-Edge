# Fork notes (SABERBIRD/Smart-Edge)

Decisions agreed for this fork. Reviews check the code against this file.

## Scope

The fork adds only:

- a full grid for the pinned panel (1–8 columns) with native Android widgets;
- All Apps opening in place of the pinned panel, because the wider grid and
  All Apps no longer fit side by side;
- the fix for the keyboard reopening when the panel is swiped open from a
  visible keyboard.

Everything else stays as in upstream (Imtiaz-Official/Smart-Edge).

## Holding and editing (same on both panels)

Agreed on 21.12.2026 from the mockup, based on the Samsung edge panel (drag an
app to the top or bottom for split screen, to the centre for a pop-up window;
pencil to edit) and the Pixel launcher (touch and drag moves an item).

- **Tap** opens the app, as in upstream.
- **Hold** always picks the item up. Releasing it without moving does nothing.
- **Pinned panel, drag inside the panel:** moves the icon or widget on the grid
  at once, with no edit mode.
- **Hold a widget and let go without moving** (agreed 22.12.2026, as on the
  Android home screen): edit mode opens with that widget selected, so its
  resize frame shows. Holding an app and letting go still does nothing. A
  widget may move a little under the finger, so it gets twice the usual slop
  before the hold is cancelled.
- **Drag an app past the panel's edge** (only with "Drag to Split-Screen" on),
  agreed 22.12.2026: the panel hides fully and the zones fill the screen.
  - Top split and Bottom split keep the full width, 30% of the height each.
  - The middle row (40%) holds a narrower Window zone and, on the side the
    panel opened from, a column with two equal cards: "Back to panel" and
    "Cancel". They highlight like the other zones.
  - Drop on a zone: split top, floating window, split bottom (upstream logic).
  - Drop on "Cancel" (or on "Back to panel"): nothing happens, the panel
    comes back.
  - Rest on "Back to panel" for a moment (300 ms): the panel comes back and
    the icon keeps moving on the grid. The zones don't come back until the
    finger has been over the panel again.
  - From All Apps the column holds only "Cancel", at full height.
- **All Apps, hold and drag** (only with the switch on): the same zones. With
  the switch off, holding does nothing there.
- **Bottom row** (both panels, agreed 22.12.2026): the All Apps arrow sits in
  the corner on the panel's screen-edge side, the pencil in the opposite
  corner. They swap with the side the panel was actually opened from (also
  with "both sides"). When the panel is narrower than both buttons side by
  side (about 100 dp, usually one column), the pencil stacks above the arrow.
  Inside a folder only Back shows.
- **One switch for both buttons:** Appearance → "Buttons at the bottom of the
  panel" (the old "show arrow" setting) hides the arrow and the pencil on both
  panels. Without them, icons still move by holding, and a widget is resized by
  holding it and letting go. As in upstream, with the arrow hidden there is no
  way into All Apps.
- **Editing the pinned panel:** the pencil turns on edit mode (remove marks,
  widget resize) and becomes a check mark to finish. The grid has no edit tile.
  The arrow opens All Apps; during edit mode it opens All Apps with its plus
  and check marks, and coming back from All Apps returns to edit mode.
- **All Apps editing:** the same bottom row: the pencil (a check mark while
  editing) and the arrow back to the pinned panel. The top header row with
  "All apps" and the "Edit" button is gone; "Recommended" and "All apps" are
  equal subheaders in the list. Plus adds the app and becomes a check mark,
  the check mark removes it. The check mark at the bottom ends edit mode and
  the list stays open, as in upstream. When All Apps closes, the pinned panel
  scrolls to the last added app.
- **Auto-close** waits while the pinned panel or All Apps is in edit mode and
  while an app is being dragged.

## Widgets

- Adding a widget with plus in the Widgets tab of All Apps: All Apps closes,
  the pinned panel scrolls to the new widget and opens in edit mode with its
  resize frame. Adding works like adding an app: the widget takes the first
  free cell.
- Settings → pinned apps has a Widgets tab next to "All" and "Pinned": the
  switch adds a widget to the first free cell or removes an added one.
- No system widget picker window (it is broken on the owner's Nothing phone).
  Android's own "allow to create widgets" prompt can still appear once.

## All Apps

- The column choice for All Apps (2 or 3) is a slider in a dialog
  (requested by the owner).
- All Apps opens and closes with the original spring animations; the pinned
  panel returns underneath it when it closes.
- The All Apps "gap" (Interaction) and "max height" (Appearance) settings are
  hidden: All Apps takes the pinned panel's place at full height, so they had
  no effect.

## Keyboard fix

- Opening from the edge handle waits for the app list refresh, like upstream.
- Window changes are ignored for `PanelInputSession.HANDLE_OPEN_GRACE_MS`
  after an edge opening, because Android reports no event for the end of the
  keyboard's focus hand-off.

## Where each change goes

Agreed on 22.12.2026. Four PRs to upstream, in this order; each later one is
built on the previous one:

1. **Bug fixes.** Bugs that also exist in upstream: the keyboard fix and the
   fixes on the branch `fix/upstream-bugs` (for example the All Apps flicker).
   No separate keyboard PR. With "both sides", upstream turns the arrow,
   handles flings and sets margins by the saved side instead of the side the
   panel opened from; that fix belongs here too.
2. **Grid only.** The pinned panel changes from fixed columns to a grid, plus
   the grid settings with previews for the pinned panel and for All Apps.
   All Apps opens in place of the pinned panel, because the wider grid and
   All Apps no longer fit side by side. No dragging on the grid: a new icon
   fills the first free cell, and removing an icon shifts the rest to close
   the gap, so icons always sit together in order, as in upstream.
3. **Our interface.** Hold-and-drag on both panels, edit mode, the pencil and
   arrow buttons and their placement, the split / window / cancel / back drop
   targets, and the All Apps changes.
4. **Widgets.** Widget support and all of its interface together (adding,
   moving, resizing, the widgets tab), built on PR 3. Widgets are listed in our
   own tab; no system widget picker window is used.

A bug that our own changes cause is fixed in the PR it belongs to. The test
build `claude/gridtest-1.4` combines everything, so every fix is also
committed there. The branches will be split this way only when the PRs are
prepared.

## Test builds only (not for upstream)

The commit "Build 1.4.0 Grid Test with the existing test signature…" (test
signing key, CI workflows, smoke scripts, test preference migration) exists
only for test APKs and must not go into an upstream PR.
