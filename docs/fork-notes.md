# Fork notes (SABERBIRD/Smart-Edge)

Decisions agreed for this fork. Reviews check the code against this file.

## Scope

The fork adds only:

- a full grid for the pinned panel (1–8 columns) with native Android widgets;
- while All Apps is open, the pinned panel shrinks to one column as in upstream
  (apps in order with no gaps, widgets hidden);
- the fix for the keyboard reopening when the panel is swiped open from a
  visible keyboard.

Everything else stays as in upstream (Imtiaz-Official/Smart-Edge).

## Holding and editing (same on both panels)

Agreed on 21–22.12.2026 from the mockups, based on the Samsung edge panel (drag
an app to the top or bottom for split screen, to the centre for a pop-up
window) and the Android home screen (Nothing, Pixel: hold and drag moves, hold
and let go opens a menu).

- **Tap** opens the app, as in upstream.
- **Hold and drag** moves the icon or widget on the pinned grid at once, with
  no edit mode. A drag that ends, even back on the same cell, just ends.
- **Hold and let go without moving** opens the item's menu (agreed
  22.12.2026), the same for icons and widgets:
  - app: "App info" (Android's app settings) and "Remove from panel";
  - shortcut, folder or tool: "Remove from panel";
  - widget: "Resize", "Widget settings" (only when the widget has a settings
    screen) and "Remove" (asks first, since the widget may lose its setup).
  Choosing an item or touching outside closes the menu.
  The menu uses the panel's own look (the selected panel style, colours,
  border and corner radius), not a plain system popup (agreed 23.12.2026). It
  opens by the finger, below the touch point, or above it when there is no
  room below, and always stays on the screen.
- **Resize** shows the frame on that widget: drag inside it to move, drag a
  handle to resize. There is no Done button: any tap or hold anywhere except
  the framed widget (another icon, empty space, the tools, the arrow, outside
  the panel) or Back
  closes it at once and returns to the normal state, as on the home screen
  (agreed 23.12.2026). That touch does nothing else. The handles sit inside the widget (never
  clipped by the panel edge), have a 48 dp touch area, and are excluded from
  the system back gesture near the screen edge.
- **After dragging a resizable widget** and letting go, its resize frame
  shows, as on the home screen (agreed 23.12.2026). Widgets that can't be
  resized and icons just stay where they were dropped.
- **A tap inside a widget that opens an app** hides the panel at once instead
  of sliding it out after the app has appeared (agreed 23.12.2026). Android
  doesn't tell the panel in advance that a widget tap opens an app, so the
  panel goes the moment the new app's window is reported; buttons that work
  inside the widget (play, toggles) leave the panel open.
- The pinned panel has no pencil any more: everything it did is in the menu.
  Removing several apps at once is done with the check marks in All Apps edit
  mode, as in upstream.
- A widget may move a little under the finger, so it gets twice the usual slop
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
- **Auto-close** waits while a widget's resize frame is shown, while All Apps
  is in edit mode and while an app is being dragged.

## All Apps (agreed 22.12.2026: back to the upstream model)

- The arrow opens All Apps beside the pinned panel, as in upstream. The pinned
  panel stays visible and shrinks to one column: apps fill it in the grid's
  reading order with no gaps, widgets are hidden, a long list scrolls. The
  upstream edit tile (pencil) appears at the end of the column and turns on
  All Apps edit mode. In the column icons don't move, but dragging an app out
  to the split zones still works. When All Apps closes, the panel goes back to
  its full grid with a short width animation that starts together with All
  Apps sliding out, with no wait between them (agreed 23.12.2026).
- Scroll positions (agreed 22.12.2026): opening All Apps shows the end of the
  column with the edit tile, as in upstream; closing it returns the full grid
  exactly to where it was. The one-column state never becomes the remembered
  scroll position. The edit tile keeps its full height at the end of the
  column. (Upstream also kept the end-of-list position after closing; that
  fix is on the bug-fix line.)
- The pinned panel's bottom row is the upstream arrow alone, centred; the
  setting is the upstream "Show App Drawer Arrow" again.
- All Apps keeps the upstream header "All Apps" with the Edit button. The
  "Apps / Widgets" tabs appear only in edit mode. "Done" ends edit mode and
  the list stays open, as in upstream.
- The upstream All Apps gap (Interaction) and max height (Appearance) settings
  work again.
- The column choice for All Apps (2 or 3) is a slider in a dialog
  (requested by the owner).
- Closing All Apps (agreed 23.12.2026): one tap anywhere outside All Apps
  and the pinned panel, or one Back swipe, always closes All Apps; the next
  one closes the panel. A tap on the pinned column itself still opens the app.
- Back with All Apps open closes it on the first press, also when the search
  field has focus but no keyboard is shown (upstream needed two presses).
- The Widgets tab switches at once and shows a spinner while the list loads in
  the background; switching back to Apps never waits.
- The pinned panel's tools (screenshot, power, volume, brightness, system
  info) fill rows across the panel's width, as many to a row as fit, with equal
  gaps between them and to the edges; one tool sits in the middle. On a
  one-column panel this is one per row, as in upstream.
- The two grid settings ("Panel grid", "All Apps grid") use icons in the same
  tile style.

## Grid cells and icon size (agreed 23.12.2026)

- Cells always keep their shape: they are never stretched or squashed to fill
  the screen. When the chosen icon scale and column count don't fit the
  screen width, the whole grid is scaled down until it fits.
- All Apps and the one-column panel use the icon size the full pinned grid
  really ends up with, so an icon is the same size everywhere.
- No dashed cell grid is drawn, as in upstream; while dragging, only the
  target outline shows.
- The panel never grows taller than the screen at icon scales above 1. This
  is an upstream bug (the max height was multiplied by the scale after it
  was limited to the screen), so the fix belongs to the bug-fix PR.

## Widgets

- Adding a widget with plus in the Widgets tab of All Apps: All Apps closes,
  the pinned panel returns to its full grid and shows the new widget with its
  resize frame. The widget takes the first free cell.
- A widget opens its settings screen when it is added only if it requires
  them. Widgets that mark their settings optional (Android 12+) are added at
  once, as on the home screen; their settings are in the widget's hold menu.
  Leaving the settings screen with Back adds nothing.
- Settings → pinned apps has a Widgets tab next to "All" and "Pinned". A
  widget can be added more than once, so each row has plus (add a copy) or
  minus (remove this copy) instead of an on/off switch. The tab loads in the
  background with a spinner.
- Widget size (agreed 23.12.2026): widgets are measured in home-screen cells,
  like Nova Launcher's subgrid. The panel's columns are a finer grid for icons
  only: a widget keeps its size in home-screen cells and spans as many panel
  columns as that takes, so with more columns it spans more of them. The
  widget is told its real size and is not zoomed, so it shows the same
  content and text size as on the home screen at any column count. The resize
  frame steps in whole home-screen cells. A widget wider than the panel is
  limited to the panel's width. A widget is never shown smaller than the
  minimum size it allows (a widget squeezed below it can draw nothing).
- Visible rows (explained 23.12.2026): the panel's max height is multiplied by
  the icon scale, as in upstream. Our cells keep their shape and grow exactly
  with the scale, so the panel shows the same number of rows at any scale;
  upstream rows have parts that don't scale, so its row count drifts a
  little. Left as is.
- No system widget picker window (it is broken on the owner's Nothing phone).
  Android's own "allow to create widgets" prompt can still appear once.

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
   panel opened from; that fix belongs here too. So does the All Apps Back fix
   (closing on the first Back when the search field only had focus), the
   panel height limit at large icon scales, and the Ukrainian strings that
   upstream still showed in English (with the default icon pack name taken
   from the strings).
2. **Grid only.** The pinned panel changes from fixed columns to a grid, plus
   the grid settings with previews for the pinned panel and for All Apps, and
   the tools laid out across the panel's width. While All Apps is open the
   panel shrinks to one column, as in upstream. No dragging on the grid: a new
   icon fills the first free cell, and removing an icon shifts the rest to
   close the gap, so icons always sit together in order, as in upstream.
3. **Our interface.** Hold-and-drag on both panels, the hold menu for apps,
   and the split / window / cancel / back drop targets.
4. **Widgets.** Widget support and all of its interface together (adding,
   moving, the widget menu and resize frame, hiding widgets in the one-column
   state, the widgets tabs), built on PR 3. Widgets are listed in our
   own tab; no system widget picker window is used.

A bug that our own changes cause is fixed in the PR it belongs to. The test
build `claude/gridtest-1.4` combines everything, so every fix is also
committed there. The branches will be split this way only when the PRs are
prepared.

## Test builds only (not for upstream)

The commit "Build 1.4.0 Grid Test with the existing test signature…" (test
signing key, CI workflows, smoke scripts, test preference migration) exists
only for test APKs and must not go into an upstream PR.
