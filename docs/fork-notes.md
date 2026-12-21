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

## Long press on the pinned panel

Long press follows the original "Drag to Split-Screen" switch, as upstream does:

- **Switch on:** long press on an app starts the original split-screen /
  freeform drag (the three drop zones). Long press on widgets, folders and
  tools does nothing. The grid is edited through the pencil tile, which is
  always shown after the last item.
- **Switch off:** long press edits the grid (pick up and move). The pencil
  tile appears only while editing and opens All Apps to add apps or widgets.

## All Apps

- Long press on an app in All Apps enters edit mode and pins the app.
  Upstream does nothing on this long press, so no original behaviour is lost.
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

- **Feature lines:** the keyboard fix and the grid with widgets. A bug that our
  own changes caused is fixed together with the feature it belongs to.
- **Upstream bug fixes:** a bug that also exists in upstream and has nothing to
  do with our features (for example the All Apps list flashing before its entry
  animation) gets its own commit on the branch `fix/upstream-bugs`, made from
  upstream `main`. It can become its own PR or one "bug fixes" PR, separate from
  the feature PRs.
- **Test build:** `claude/gridtest-1.4` combines everything, so every fix is
  also committed there.

## Test builds only (not for upstream)

The commit "Build 1.4.0 Grid Test with the existing test signature…" (test
signing key, CI workflows, smoke scripts, test preference migration) exists
only for test APKs and must not go into an upstream PR.
