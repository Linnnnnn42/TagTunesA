# TagTunes (Android)

A tag-based local music player for Android, written in Kotlin with Jetpack Compose.
It is a native rewrite of [TagMusicPlayer](https://github.com/Linnnnnn42/TagMusicPlayer) (React Native / Expo).

Other languages: [English](README.md), [中文](README-zh.md).

## Features

### Playback
- Play / pause, previous / next, seeking, shuffle and repeat (off / all / one)
- Background playback through a Media3 `MediaSessionService`: media notification, lock screen,
  headset and Bluetooth controls, pauses when headphones are unplugged, handles audio focus
- The queue is the list you started playing from (the mix or the (filtered) song list)
- The last queue and position are restored (paused) on the next launch
- Unplayable files are skipped with a notice

### Music library
- Scans the device's music through MediaStore. The library scope is either chosen folders (by
  default the shared `Music/` folder; tick them in a folder tree per storage volume, subfolders
  included, with each folder's song count) or all music; tags stay when the scope changes
  (the scope can be widened to all music in Settings without losing any tags)
- Incremental updates: only new / modified files are parsed again, deleted files are removed;
  the library also refreshes automatically when files change on the device
- Tags are read with jaudiotagger (MP3, FLAC, OGG, M4A, WAV, ...), falling back to
  `MediaMetadataRetriever`: title, artist(s), album, cover, lyrics (ID3 USLT / SYLT, Vorbis
  `LYRICS` / `UNSYNCEDLYRICS`, MP4 `©lyr`), plus a sidecar `.lrc` file when readable
- Duplicate songs (in Settings) lists songs you have more than once, almost certain ones apart from
  possible other versions; listen, compare and move copies to the system's trash. The copy that
  stays gets their tags and plays (Android 11+)
- Long-press a song, in Songs, in Mix or in a preset, to pick several and tag or delete them together. Songs stay
  picked while you search for more or change the filter; *select all* takes those the list shows
- Swipe a song left for its panel: its tags, matching, editing and deleting
- Deleted songs go to the system's trash, and their tags and plays are deleted (Android 11+)
- Search by title, artist and/or lyrics; sort by title, artist, date added or duration. The
  search box hides above the song list: pull the list down at its top (or tap the search
  button) to reveal it; the search keeps filtering while it is tucked away. Words separated by
  spaces must all be found (each in any of the fields searched); a phrase in quotes (`"…"`,
  `“…”`, `「…」`) is exact: the whole title, one whole artist, or a whole word of the lyrics.
  The two mix
- Tap the artist in the full player to search for that artist's songs; with several artists
  (separated by `/`, `、`, `;`, `feat.` and the like), the one tapped
- Artist names (in Settings, or a tap on the artist in a song's sheet) says whether a name with a separator in it is one
  artist or several, where the general rules get it wrong. It is remembered by the name, for all songs, and kept in
  the app only
- Long-press a lyric line in the full player ("big bang"): the line and its translations are split
  into words with the system's ICU word breaker; pick some to search all lyrics for them, or copy
  them. Words picked side by side make one phrase; the others are separate words that must all
  be found
- With [Lyrico](https://github.com/Replica0110/Lyrico) installed, edit a song's tags, lyrics and
  cover in it from the song sheet, or by swiping up in the full player ([external edit](https://replica0110.github.io/Lyrico/guide/external-edit.html)). The system
  first asks to allow modifying the file; once Lyrico saved, the song is read again
- Comments: with a plugin that has them, a swipe up in the full player shows the comments of the platform the song is
  matched on, with likes and replies. They are only for reading and are not stored

### Tags
- Create tags with the **+** button (optionally as a group tag right away). Nest, rename and
  delete a single tag by swiping it left; long-press a tag (or tap the select button) to pick
  several and delete them at once. Deleting asks first and can be undone. Names are validated
  (not empty, no emoji, < 25 characters, unique ignoring case)
- **Nested tags**: a tag can contain other tags, e.g. *Cantonese*, *Hokkien* and *Mandarin*
  under *Chinese*. A tag may have several parents, but can never end up inside itself. Songs of a
  sub-tag also count under all its ancestors. In the Tags tab every top-level tag is a card
  holding its folder tree (with connector lines; tap a folder to fold it); the *Nest* action
  in the swipe menu picks parents and sub-tags or creates a sub-tag
- **Group tags** (the *Group only* switch in the *Nest* sheet) only organize sub-tags, like
  *By language* above *Chinese* and *English*: they can't be put on songs, but can still be used
  in the Mix, where they stand for all their sub-tags
- *Move to a folder* moves the files of a tag's songs, sub-tags included, into a folder inside
  `Music/`; tags and play counts stay, and the last move can be undone (Android 11+)
- Each tag row cycles through the covers of random songs under it (up to three, one per album;
  drawn anew each time the app starts)
- Attach tags to the playing song from the full player, or to any song by swiping it left
  in a list. In both places *New tag* creates a tag and puts it on the song
  at once; in the full player its dialog takes the cover colors. Tags a song already has through
  a sub-tag are marked
- Change the tags of several picked songs at once: each tag shows whether all, some or none of them have it, those
  you don't tap stay as they are, and the change can be undone
- *Artists*, below the app's own tags, lists all artists of the library with a search box, by number of songs or A to Z.
  They are worked out from the songs and are no tags of yours: they can't be put on songs, and Tagi isn't told about them
- Put several names of one artist together (*Other names…* in an artist's panel), such as *Lo Ta-You* under *罗大佑*: one of
  them is shown everywhere, and search, sorting, Mix, presets and duplicates take them as one artist. The files stay as they are.
  *May be the same artist*, on top of the artists, lists all names such as *罗大佑 (Lo Ta-You)* with those they may belong to,
  group by group, to merge or ignore; nothing is merged by itself
- **Mix tab**: mix a playlist from tags. The tag filter hides above the playlist: pull the
  list down (or tap the filter button) to show it, push it back up or scroll to hide it. Each tag
  cycles *neutral → include → require → exclude* (a long press requires an unused tag and resets any other): the playlist holds the songs carrying any
  included tag ("or"), every required tag ("and") and no excluded tag ("not"), counting sub-tags.
  Include *Chinese* and exclude *Cantonese* for every other Chinese song; include *Japanese* and
  *Cantonese* and require *Pop* for their pop songs. Required tags alone filter the whole
  library. The filter is saved. Artists can be picked too, from a list with a search box, and combine with tags
  in the same way, in Mix and in presets: include an artist and exclude *Live*

### AI tag helper
Optional, using your own [DeepSeek](https://platform.deepseek.com) API key (set in Settings, stored
only on the device). Open it from the ✨ button on the Tags tab, or *AI suggest* in a song's tag sheet.
- **Tag songs**: one song, the playing song, or songs chosen as in Mix by including, requiring and
  excluding tags and artists (by default those without tags). The AI gets your tag
  tree (parents and groups included) and picks tags for each song. Review the result song by
  song (added tags are marked, removed ones struck through), then merge it into the current tags
  or replace them; undo is offered. Songs are sent in small batches with progress; songs that got
  no answer can be retried without losing the rest
- **While playing**: once a song has played for 10 seconds the AI picks tags for it in the
  background (by default only for songs without tags; both can be turned off). Swipe to the tags
  page of the full player to see them as dashed chips: add one, add all, or ask again. Answers
  are kept until the tag library changes, so replaying a song costs nothing
- **Tidy up tags**: say in your own words how the tag library should change, or pick a quick
  request (build a tag system from scratch, add missing tags, merge duplicates, tidy the tree,
  remove unused tags, split tags that lump too much together). The AI proposes new tags, renames,
  deletions, merges, moves and splits, each with a reason (for a split, choose song by song which
  new tag it goes to, and whether the old tag stays as a group); they are checked against the library first (taken names, unknown tags and cycles are
  left out). Tick the ones to keep (changes that depend on an unticked one are skipped), ask for
  a revision in plain words, then apply them all at once; undo restores the whole library. After
  building a tag system it offers to tag all songs right away
- **Finding songs for tags**: check only the tags to apply (or tap a tag on the Tags page, then *Let
  the AI find songs*); the AI goes through the chosen songs that don't have them yet, guided by the songs that do and by the tag's place in
  the tree, and you add it to the ones you confirm
- **Thinking per task**: suggestions while playing, tagging songs, tidying up tags and finding
  songs for a tag each get their own effort (fast / balanced / thorough; by default balanced,
  fast, thorough and fast). The AI settings have a page of their own
- **Tagi**, the helper's mascot: a little tag with a face that thinks, cheers, dozes without an API
  key and says what it is doing ("Crate-digging…"). Pick its look in Settings: kaomoji (the
  default) or pixel art, moving smoothly (the default) or frame by frame like an old game
- Settings choose the model (DeepSeek Flash can look at covers, V4 Pro is stronger but can't),
  the thinking effort per task (see above) and which song information is sent
  for each task (title, artist, album, lyrics, cover, current tags). Songs tagged "Hidden from Tagi"
  have a setting of their own, by default nothing is sent about them. Requests use DeepSeek's JSON
  output mode

### Listening statistics
- Every listen is recorded on the device, including background and lock-screen playback: when
  it started, how long it was actually played and the song's length. A listen counts as a play
  once the song (longer than 30 s) has played for half its length or 4 minutes. The Songs tab
  can sort by it, and it is the base for future recommendations

### Interface
- Floating mini player above the tab bar with the current synced lyric line and progress;
  tap or swipe it up for the full player, long-press it to find the playing song in the list
  (the Mix, or Songs when you're on that tab; a song missing from the Mix is
  found in Songs, or Settings can make it ask first). For bilingual lyrics it shows the original by
  default, or the translation or both (set in Settings)
- Status bar lyrics on Meizu Flyme: the line being sung scrolls in the status bar while playing
  (switch in Settings, shown only on devices that support it)
- Rounded previous / play / next in the media notification and on the lock screen, matching the
  app's own icons (switch in Settings; where the system shows the app's icons, such as Flyme)
- Full player themed with colors extracted from the album cover (Palette), synced lyrics line,
  and a scrolling lyrics view that follows playback, keeps the current line centered and fades
  out towards the edges (tap a line to seek). Swipe left for the song's tags: the cover, title and
  play button glide into a compact header following your finger, and the rest of the screen holds
  the AI suggestions and every tag by group. Swipe right for the play queue, in play order (the
  shuffled order while shuffle is on), opened at the current song; tap a song to play it. Swipe up for the
  song's comments, with matching and Lyrico above them; sideways they take the cover's place, beside
  the controls. Drag down or press back to close. The status bar stays hidden; a swipe from the top edge shows it for
  a moment
- While Zen mode runs, a small ring at the top right of the full player shows how far the current phase has come; tap it
  for the same panel as on Zen mode's page (time left, pause, skip, end, music, keeping the screen on). In the settings
  it can be put around the camera's hole in the screen instead, and its size and thickness changed; a session can also
  open the player when it starts, rather than Zen mode's page
- Double-tap a tab's header to jump back to the top of its list
- Synced LRC lyrics, including lines sharing a timestamp and `[offset:]`. Word-timed lyrics
  (enhanced LRC `<mm:ss.xx>` or time tags inside the line) light up word by word in the full
  player. Among lines sharing a timestamp, a Latin-script line under a Chinese / Japanese /
  Korean original is recognised as its pronunciation (romaji, Jyutping, pinyin) and shown above
  it; the others are translations
- Splash screen with the logo, light or dark with the system; the library shows right after, even on the first launch, filling up as the first scan reads the songs (the Songs tab shows its progress)
- Theme color for the whole app: by default the playing song (by default
  Material's softer pick from the whole cover, or matching the player: only colors the player shows, its
  background when colored, else its title color, kept vivid, or soft or grey when the player is; gliding from song to song;
  a cover with only a faint hue gives a soft low-color theme, a black-and-white one a grey theme; songs without a cover use a fallback color), or a fixed color
  (eight to choose from), or the wallpaper on Android 12+; the player
  keeps its own cover colors
- Settings page (gear on the Songs tab): library scope, rescan, duplicate songs, artist names; Appearance (system / light / dark,
  theme color, how presets are shown, app language); Playback and lyrics (player lyrics, floating player, notification,
  battery optimization);
  AI tag helper; plugins; back up and restore, reset to defaults (which keeps the library, tags and API key); about (version,
  source code, license, open source libraries with their license texts)
- Plugins (in Settings): run plugins made for [MusicFree](https://github.com/maotoumao/MusicFree) to look up
  information about music, never to play or download it. TagTunes comes with none and recommends none: add
  them from a link, a file or a subscription source (a list of plugins), and sync or update them when you
  want to. Each shows what it can do and which hosts it contacted, and runs in a process of its own without
  access to your music or the app's data. They use https only, unless you allow http
- Matching songs with platforms (in Settings → Plugins, or for one song in the player or its sheet): songs downloaded with
  MusicFree are known from their files, the others are searched for with your first plugin and compared by title,
  artist, length and version. You confirm the results; they are kept in the app, never written into your files.
  The web page of a matched song can be opened or shared, once you have pasted one link for its platform
- Importing playlists (in Settings → Plugins): paste a link, and the songs of it that you have get a tag of your choice after
  a preview; update it whenever you want to
- English and Chinese, with the per-app language setting on Android 13+; light and dark theme
  (on Flyme, turn off the system's forced dark mode for third-party apps, otherwise the system
  color-inverts the app on top of its own dark theme)

## Tech stack

| Area | Library |
| --- | --- |
| UI | Jetpack Compose, Material 3 |
| Database | Room (songs, tags, song–tag links with cascading deletes) |
| Preferences | DataStore |
| Playback | Media3 ExoPlayer + MediaSession |
| Tags / metadata | jaudiotagger, MediaMetadataRetriever |
| Cover colors | AndroidX Palette |
| Images | Coil 3 |
| AI tag helper | DeepSeek chat completions (JSON mode) over `HttpURLConnection` + `org.json` |
| Plugins | QuickJS (quickjs-kt) in an isolated process, OkHttp |

```
app/src/main/java/io/github/linnnnnn42/tagtunesa/
├── data/          Room entities & DAOs, repositories, MediaStore scanner, metadata reader,
│                  DeepSeek client and prompts (data/ai)
├── domain/        Pure Kotlin logic: LRC parser, tag filter, name validation, search, cover colors,
│                  matching AI suggestions to the tag tree
├── playback/      PlaybackService (MediaSessionService) and PlayerController (MediaController)
├── plugins/       Plugins: keeping, syncing and updating them, their engine and their requests;
│                  what runs in the isolated process is in plugins/script
└── ui/            ViewModels, screens, mini / full player, shared components, theme
```

The `domain` package and the AI prompt / answer parsing have JVM unit tests: `./gradlew testDebugUnitTest`.

## Build

Requirements: Android Studio (or JDK 17+ and the Android SDK with platform 36).

```shell
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease      # app/build/outputs/apk/release/app-release.apk (minified)
./gradlew installDebug         # install on a connected device
```

Release builds are signed with the release key when it is set up: a `keystore.properties` file at
the project root (it and any keystore are git-ignored), or environment variables of the same
names:

```properties
SIGNING_STORE_FILE=/path/to/tagtunes-release.jks
SIGNING_STORE_PASSWORD=...
SIGNING_KEY_ALIAS=tagtunes
SIGNING_KEY_PASSWORD=...
```

Without it they fall back to the debug key, so `assembleRelease` still gives an installable APK
(Gradle warns about it); published APKs are always signed with the release key.

Minimum Android version: 8.0 (API 26).

## Contributing

TagTunes is a personal project and doesn't take contributions (pull requests) for now. You are
welcome to fork it under the terms of the [GPL-3.0](#license).

### Development conventions

Commit messages follow [Conventional Commits](https://www.conventionalcommits.org/en/v1.0.0/)
(`<type>(<scope>): <description>`, e.g. `feat(tags): add tag filter`). Enable the
hook that checks this once after cloning:

```shell
git config core.hooksPath .githooks
```

Icons: use the filled Material icons (`Icons.Rounded.*`, or `Icons.AutoMirrored.Rounded.*` for
icons that flip in right-to-left layouts) unless there is a specific reason for another style.

[CI](.github/workflows/ci.yml) runs on every push to `main` and every pull request: it checks the
commit messages (the hook's rules), runs the unit tests and Android lint, and builds the APK. Any
lint warning fails it: fix it, or where lint is wrong, ignore it with `tools:ignore` / `@Suppress`
and the reason. To run the same locally:

```shell
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

Database changes: raise the version in `AppDatabase`, add its migration (an `AutoMigration` where
Room can work it out) and commit the new schema Room exports to `app/schemas`.
[MigrationTest](app/src/test/java/io/github/linnnnnn42/tagtunesa/data/db/MigrationTest.kt) upgrades
databases of every earlier version with their data, and fails when a migration is missing or loses
data, since a lost database loses the tags people gave their songs.

[Dependabot](.github/dependabot.yml) proposes newer dependencies and GitHub Actions weekly as pull
requests, minor and patch updates together in one, with Conventional Commits messages
(`build(deps): …`, `ci(deps): …`). Merge them with "Rebase and merge" to keep `main`'s history
linear.

### Releases

Versions follow [Semantic Versioning](https://semver.org/spec/v2.0.0.html), read off the commits since the last
release:

| Commits | Version |
|---|---|
| A breaking change (`!` or `BREAKING CHANGE:`): data or settings that can't be carried over, a higher minimum Android version, a feature taken away | Major, 1.4.2 → 2.0.0 |
| `feat` | Minor, 1.4.2 → 1.5.0 |
| Only `fix` / `perf` | Patch, 1.4.2 → 1.4.3 |

`docs`, `refactor`, `chore` and the like don't make a release on their own.

To release:

1. Run lint on `main` (`./gradlew :app:lintDebug`; it is slow, so it runs before a release rather
   than for every change). Fix what it finds in one commit, `chore(lint): …`, or ignore a warning
   where lint is wrong, as above.
2. Set `appVersion` in `app/build.gradle.kts`; `versionCode` follows from it
   (major × 10000 + minor × 100 + patch, so 1.2.3 is 10203).
3. Add the version's section, with the date, to [CHANGELOG.md](CHANGELOG.md) and its Chinese
   counterpart [CHANGELOG-zh.md](CHANGELOG-zh.md); the release notes are both, English first.
4. Commit as `chore(release): 1.2.3`, tag it `v1.2.3` and push both:
   `git push origin main v1.2.3`.

Pushing the tag runs the [release workflow](.github/workflows/release.yml): it checks that the tag
matches `appVersion`, runs the unit tests, builds the APK signed with the release key and
publishes a GitHub release `TagTunes 1.2.3` with `TagTunes-1.2.3.apk` and both changelogs' sections as
its notes. It needs these repository secrets:

| Secret | Value |
|---|---|
| `SIGNING_KEYSTORE_BASE64` | The keystore file, base64-encoded |
| `SIGNING_STORE_PASSWORD` | The keystore's password |
| `SIGNING_KEY_ALIAS` | The key's alias |
| `SIGNING_KEY_PASSWORD` | The key's password |

Keep the keystore and its passwords backed up somewhere safe: Android only updates an app with an
APK signed by the same key, so a lost key means users have to uninstall (losing their tags) to
move to a new one.

## Acknowledgements

TagTunes is built on these libraries, under their own licenses. Their copyright notices and license texts are in
[licenses](licenses), and in the app under Settings → About → Open source libraries.

| Library | Used for | License |
|---|---|---|
| [Media3](https://developer.android.com/media/media3) | Playback and media session | Apache-2.0 |
| [jaudiotagger](https://bitbucket.org/ijabz/jaudiotagger) | Reading audio tags | LGPL-2.1-or-later |
| [Coil](https://coil-kt.github.io/coil/) | Image loading | Apache-2.0 |
| [Jetpack Compose](https://developer.android.com/compose), [Room](https://developer.android.com/training/data-storage/room), [DataStore](https://developer.android.com/topic/libraries/architecture/datastore), [Palette](https://developer.android.com/develop/ui/views/graphics/palette-colors) and other AndroidX libraries | UI, database, settings, cover colors | Apache-2.0 |
| [MaterialKolor's Material Color Utilities](https://github.com/jordond/materialkolor) | Theme colors from covers | Apache-2.0, MIT |
| [kotlinx.coroutines](https://github.com/Kotlin/kotlinx.coroutines) | Concurrency | Apache-2.0 |
| [Kotlin standard library](https://kotlinlang.org/) | The language's own library | Apache-2.0, BSD-3-Clause |
| [Guava](https://github.com/google/guava) | Used by Media3 | Apache-2.0 |
| [quickjs-kt](https://github.com/dokar3/quickjs-kt) | Running plugins | Apache-2.0 |
| [QuickJS](https://bellard.org/quickjs/), [c-vector](https://github.com/eteran/c-vector) | Part of quickjs-kt | MIT |
| [OkHttp](https://square.github.io/okhttp/) | The plugins' requests | Apache-2.0 |
| [Public Suffix List](https://publicsuffix.org/) | Part of OkHttp | MPL-2.0 |
| [cheerio](https://cheerio.js.org/) and what it needs | For plugins to use | MIT, BSD-2-Clause, ISC |
| [crypto-js](https://github.com/brix/crypto-js), [Day.js](https://day.js.org/), [he](https://github.com/mathiasbynens/he) | For plugins to use | MIT |
| [qs](https://github.com/ljharb/qs) and what it needs | For plugins to use | BSD-3-Clause, MIT |
| [big-integer](https://github.com/peterolson/BigInteger.js) | For plugins to use | Unlicense |
| [Okio](https://square.github.io/okio/) | Used by Coil, DataStore and OkHttp | Apache-2.0 |
| [Accompanist Drawable Painter](https://google.github.io/accompanist/) | Used by Coil | Apache-2.0 |
| [Protocol Buffers](https://protobuf.dev/) | Part of DataStore | BSD-3-Clause |
| [Noto Sans CJK](https://github.com/notofonts/noto-cjk) (font) | Tagi's kaomoji face | OFL-1.1 |
| [Source Han Serif](https://github.com/adobe-fonts/source-han-serif) (font) | The characters of Zen mode's nine-nines winter chart | OFL-1.1 |

jaudiotagger is used unmodified, as published on Maven Central; its source is available from
the link above.

Tagi's kaomoji are drawn in TagiFace, a subset of Noto Sans CJK SC Bold reduced to the few
characters they use and renamed, © 2014-2021 Adobe (http://www.adobe.com/). It remains under
the SIL Open Font License 1.1, whose text is in [licenses/OFL-TagiFace.txt](licenses/OFL-TagiFace.txt)
and in the font itself; [tools/tagi_face_font.py](tools/tagi_face_font.py) rebuilds it from the
original font.

The characters of Zen mode's nine-nines winter chart (九九消寒图) are drawn with the outlines
of TagiXiaohan, a subset of Source Han Serif TW SemiBold reduced to the chart's nine characters and renamed,
© 2017-2024 Adobe (http://www.adobe.com/), with Reserved Font Name 'Source'. It remains under the
SIL Open Font License 1.1, whose text is in [licenses/OFL-TagiXiaohan.txt](licenses/OFL-TagiXiaohan.txt)
and in the font itself. The font is in [tools](tools), not in the app:
[tools/xiaohan_font.py](tools/xiaohan_font.py) rebuilds it from the original font, and
[tools/xiaohan_strokes.py](tools/xiaohan_strokes.py) writes its outlines into the app's code.

## License

Copyright (C) 2025-2026 Linnnnnn42

TagTunes is free software: you can redistribute it and/or modify it under the terms of the
GNU General Public License as published by the Free Software Foundation, either version 3 of
the License, or (at your option) any later version.

TagTunes is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without
even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
GNU General Public License for more details.

You should have received a copy of the GNU General Public License along with TagTunes (see
[LICENSE](LICENSE)). If not, see <https://www.gnu.org/licenses/>.
