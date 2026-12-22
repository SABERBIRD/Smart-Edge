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
- **Drag an app past the panel's edge** (only with "Drag to Split-Screen" on):
  the panel shrinks to a narrow strip on its screen-edge side and the Top /
  Window / Bottom zones fill the rest of the screen. A small cancel circle sits
  next to the strip.
  - Drop on a zone: split top, floating window, split bottom (upstream logic).
  - Drop on the cancel circle: nothing happens, the panel comes back.
  - Drag back onto the strip: the panel comes back and the icon keeps moving on
    the grid.
  - The panel is never as tall as the screen, so there is room to leave it even
    with 8 columns.
- **All Apps, hold and drag** (only with the switch on): the same zones and
  cancel circle. With the switch off, holding does nothing there.
- **Editing the pinned panel:** the pencil button sits in the bottom row next to
  the All Apps arrow (stacked under it in one column). It turns on edit mode
  (remove marks, widget resize) and becomes a check mark to finish. The grid has
  no edit tile any more. The arrow opens All Apps; during edit mode it opens
  All Apps with its plus and check marks.
- **All Apps "Edit":** plus adds the app and becomes a check mark, the check
  mark removes it. "Done" ends edit mode and the list stays open, as in
  upstream. When All Apps closes, the pinned panel scrolls to the last added
  app.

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
   No separate keyboard PR.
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
