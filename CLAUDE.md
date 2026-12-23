# Windroid – notes for Claude

## Versioning (the owner's rule – always follow)
`MAJOR.MINOR.PATCH` (+ `-alpha.1` while in alpha), see docs/VERSIONING.md:
- MAJOR: a huge change, almost the whole app.
- MINOR: +1 for each serious new feature; PATCH resets to 0.
- PATCH: +1 for each small change (bug fix, small improvement).
Count every change since the last release. Bump `versionName` and `versionCode` (+1) in
app/build.gradle, add a section to RELEASE_NOTES.md and the history table in docs/VERSIONING.md.
Release tags have no `v` prefix (the old `v0.3.0-alpha.1` tag is stale – never reuse it).

## Conventions
- UI strings: edit tools/strings_windroid.py (or an area file tools/strings_<area>.py), then `python3 tools/gen_strings.py` (merges every tools/strings_*.py).
- Icons / wallpapers are generated: tools/make_icon.py, tools/make_wallpapers.py.
- Engine tests: tests/engine (ARM64 Wine+Box64 via qemu-user); they run in CI on every push.
- Hebrew in programs: engine/HebrewFonts.kt (fonts without Hebrew are removed and replaced);
  checked by tests/exe/wdfonts.c.
