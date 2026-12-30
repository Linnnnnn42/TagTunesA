# Changelog

All notable changes to TagTunes are listed here. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/), grouped by module rather than by kind, and versions follow
[Semantic Versioning](https://semver.org/spec/v2.0.0.html). The section of a version is also its release notes on
GitHub.

Within a version, changes come under the modules they touch, in this order, leaving out those without
changes: Songs, Tags, Mix & presets, Player & lyrics, Floating player, Tagi, Zen mode, Settings & more.
Each entry starts with its kind: **Added**, **Changed** or **Fixed**. Versions before 1.4.0 are grouped
by kind.

## [Unreleased]

### Songs
- **Added** Tag or delete several songs together, in Songs, in Mix and in a preset: long-press a song to start picking,
  then tap others or select all. Songs stay picked while you search for more or change the filter. The tag sheet shows whether all, some or none of them have a tag;
  tags you don't tap stay as they are, and the change can be undone. Deleting asks once for all of them and needs
  Android 11 or later, with up to 2000 songs at a time.
- **Changed** A long press on a song now starts picking songs. To open a song's panel, swipe it left.
- **Fixed** A search started from the player now always opens the search box, also when it finds the same songs as the
  search before.

### Tags
- **Added** All artists in one place: "Artists" on the Tags tab, with a search box, sorted by the number of songs or A to
  Z. Tap one to see the songs or to add the artist to Mix.
- **Added** Several names of one artist can be put together, such as "Lo Ta-You" and "Luo Da You" under "罗大佑": tap the
  artist on the Artists page, then "Other names…". Names that may be the same, as in "罗大佑 (Lo Ta-You)", are suggested
  at the top; nothing is put together by itself. The name you choose is then shown everywhere: in lists, in the player,
  in the notification and on the lock screen. Searching any of the names finds the songs of all of them, and sorting,
  Mix, presets and finding duplicates take them as one artist. A name can be taken out again at any time. Your music
  files stay as they are. Backups have the names too; TagTunes 1.7.0 and older can't open a backup with any.
- **Added** See all artists that may be the same at once: "May be the same artist" on top of the Artists page lists them
  group by group. Untick a name that doesn't belong, tap the one to be shown, then merge, or ignore the group. Names you
  leave unticked count as not the same artist and are ignored with the merge. Both can be undone right away, and ignored
  groups are at the bottom to be brought back. One comes back by itself only when a new name joins it. A backup of the
  settings has the ignored groups too.

### Mix & presets
- **Added** Artists can be chosen beside tags, in Mix and in a preset: "Artists" above your tags opens a list with a
  search box, and each artist chosen can be included, required or excluded as a tag can. So one artist without the live
  versions takes one artist and one tag. TagTunes finds the artists in your songs by itself; Tagi isn't told about them.
  Backups keep the artists of presets.
- **Changed** An open preset keeps its place in the list while you look at another tab.

### Tagi
- **Changed** In the AI tag helper, the songs to tag are now chosen with the same buttons as in Mix: include, require or
  exclude tags and artists, or take just the playing song. Which tags to apply is a choice of its own: all tags, or only
  those you check, which are then looked for among the chosen songs instead of the whole library. When Tagi can't start,
  a line above the button says why.

### Zen mode
- **Added** On phones with a hole in the screen for the camera, the player's Zen ring can go around it: Settings →
  Playback and lyrics → Zen mode ring. It finds the hole by itself; position, size and thickness can be adjusted.
  In the corner, size and thickness can be changed too, on any phone.
- **Added** Choose what opens when you start focusing: Zen mode's page, as before, or the player. It is in Settings →
  Playback and lyrics → Zen mode. With no song in the player, Zen mode's page opens either way.

### Settings & more
- **Added** Settings → Playback and lyrics → Ignore battery optimization asks the system to leave TagTunes out of it, so
  that background playback and Zen mode are interrupted less. Once it is on, the row opens the system's list, where you
  can turn it off again.

## [1.7.0] - 2026-12-29

Plugins made for MusicFree can look up information about your music: match songs with those on a platform, read
comments in the player, and import playlists as tags. Move songs to the trash, and say whether an artist name is one
artist or several. Zen mode can keep the music you are playing, and shows its progress and controls in the player.

### Songs
- **Added** Delete a song: long-press it and tap "Move to trash" at the bottom of the panel. The system asks first and
  keeps the file in its trash; the song's tags and plays are deleted right away, and don't come back with it.
  Needs Android 11 or later.
- **Added** Say yourself whether an artist name is one artist or several: Settings → Artist names lists those TagTunes
  isn't sure about, such as "VISUAL ARTS / Key", and finds any other. Tap what stands between two parts to join or
  split them. It counts for that name in all songs, also in longer artist tags, in the player, in search, for
  duplicates and for matching. A tap on the artist in the panel of a long-pressed song opens the same. It is only
  kept in TagTunes, never written into your files, and is part of a backup of the settings.
- **Changed** Swiping a song left far enough and letting go opens its panel, without a button to tap.
- **Changed** The pencil for editing a song in Lyrico, in the panel of a long-pressed song, is there without Lyrico
  too: greyed out, and a tap says that it isn't installed.
- **Fixed** Artists joined by an "&" without spaces are now told apart, as in "Rihanna&Calvin Harris", and so are those
  with spaces if one of the two has Chinese characters in the name, as in "伍佰 & China Blue". Each can be tapped in the
  player and is found by search, and finding duplicates and matching songs go by them too. Other names with spaces
  around the "&" stay whole, such as Simon & Garfunkel, and so do short ones in capitals such as G&G.

### Player & lyrics
- **Added** Comments from music platforms: swipe up in the player to read what others wrote on the song, each comment on
  a card of its own with its likes and replies. It takes a plugin that has comments, and the song has to be matched.
  They are only for reading, are loaded when you open the page, and are not stored. With several platforms, tap the
  platform's name to switch. When the next song starts, the page stays with the song you are reading about until you
  tap to go to the one that plays. With the phone on its side the comments take the cover's place, beside the
  controls. Matching the song and editing it in Lyrico are on this page too.
- **Changed** Swiping up in the player, or tapping the arrow at the bottom, no longer opens "more" but goes to the
  comments. What was in "more", editing the song in Lyrico, is at the top of that page, or beside it with the phone on
  its side.
- **Changed** The panels and dialogs opened from the player, for picking words and for a new tag, have clearer layers,
  still in the cover's colors, and their text is easier to read on covers that are neither light nor dark.
- **Changed** The status bar is hidden in the full player with the phone upright too, on all its pages. Swipe down from
  the top edge to see it for a moment.

### Zen mode
- **Added** While Zen mode runs, a small ring at the top right of the full player shows how far the current phase has
  come. Tap it for the same panel as on Zen mode's page: the time left, pause, skip and end, the music, and keeping the
  screen on. With the phone on its side the panel has two columns.
- **Changed** "Keep the screen on" now also counts in the full player while Zen mode runs, not only on its own page.
- **Added** "Keep the current music" for a focus or break: what is playing goes on into it, your own music or the
  preset of the block before, without stopping or starting over, and the queue, shuffle and repeat stay as they are.
  When nothing is playing, it stays quiet, and you can play something at any time. The bells ring over the music,
  which is turned down until they are done. When the whole session ends, the music still fades out and stops.
- **Changed** The music of a block is chosen from one menu, the same as on the panel of a running session: keep the
  current music, no music or a preset. Keeping it is now what a new block does, and also blocks that had no preset
  chosen or whose preset was deleted, which used to be quiet. Blocks with a preset or without music stay as you set
  them.

### Settings & more
- **Added** Plugins: Settings → Plugins runs plugins made for MusicFree, to look up information about music and
  never to play or download it. TagTunes comes with none and recommends none. Add them from a link or a file,
  or add a subscription source, a list of plugins, and sync to choose from what is in it. There is one plugin
  for each platform; adding another asks whether to replace it, and keeps what you filled in. Syncing and
  updating only happen when you tap them, and never put in an older version. Updates only come from where a
  plugin came from; another of the same name in a source replaces it only if you tick it.
- **Added** A plugin's page shows what it can do and which hosts it contacted, and has the environment variables it
  asks for. Switching a plugin off keeps its data; deleting it removes everything.
- **Added** Plugins only connect by https; "Use https only" on the plugins page can be turned off for those that need
  http. They never reach addresses in your local network.
- **Added** Match songs: Settings → Plugins → Match songs finds what the songs of your library are on a platform, to
  look up information about them later. Songs downloaded with MusicFree 1.0 or later are known from their files;
  the others are searched for with a plugin and compared by title, artist, length and version. The results come in
  three groups, certain, not sure and not found, and are only kept once you confirm them. Where it isn't sure
  you choose from several songs or search with other words, and you can play your songs right there to check. You
  can match just the songs of a tag, and stop at any time to go on later. Matches are only kept in TagTunes, never
  written into your files; they stay with the song and can be in backups.
- **Added** Match a single song: long-press it and tap the icon next to Lyrico's, or swipe up in the player, to see,
  change or remove what it is matched with. You can tell from the icon or button whether it is matched.
- **Added** Open the web page of a matched song in the browser, or share its link, with the two buttons under the match.
  TagTunes knows no platform's addresses by itself: the first time, you paste a link to that song, and from then on it
  works for all songs matched on the platform. What else is in the link, such as who shared it, is left out. The
  address can be changed or cleared on the plugin's page, stays when the plugin is deleted, and is backed up with
  the plugins.
- **Added** Drag the plugins by their handles to put them in order. The first one is asked first.
- **Added** When songs are from a platform you have no plugin for, the page for matching says how many. If a plugin only
  writes the platform's name differently, you can have it look them up: it is tried with a few songs first, and
  you are warned if the titles don't agree. The plugin's page can undo it.
- **Added** Backups can have your plugins, whether they are on, and your sources, but not what you filled in for
  plugins or the data they keep. Before restoring you see which plugins are new and which replace yours, which an
  older version never does. Version 1.6.0 can still restore everything else in such a file.
- **Added** Import a playlist: Settings → Plugins → Import playlists, paste its link, and a plugin that can reads it. Its
  songs are compared with your library, and those you have get a tag you choose, once you have seen what changes and
  confirmed. Where it isn't sure, you pick the song or none; the list of those you don't have can be copied.
- **Added** Update an imported playlist: tap "Update" to read it again and tag what is new in it or in your library. Songs
  that left the playlist lose the tag only if it came from the playlist, and one you took the tag off doesn't get it
  back unless you tick it in the preview. If many would lose it at once, or much less was read than before, none does
  unless you say so. Imported playlists can be part of a backup.
- **Changed** Parts are easier to tell apart where they had nearly one color: the cards in the settings, among duplicates
  and when moving a tag's songs to a folder or tagging by folder. In the panel of a long-pressed song the tags and
  "Move to trash" have a container each, and so do parent tags and sub-tags where a tag is nested. The actions of a tag
  and what a backup has to restore are lists in segments. In the play queue the playing song stands out more.

## [1.6.0] - 2026-12-28

Back up your tags, presets, play records and settings to a file; find and delete duplicate songs; move the
songs of a tag into a folder; and keep songs hidden from Tagi. Large libraries take much less memory.

### Songs
- **Changed** The song lists (the Mix and Songs tabs and a preset's page) show "artist · album" under
  each title, in smaller text, instead of the artist and the duration; without an album, just the artist.
- **Fixed** A song without an album tag no longer takes its folder's name for its album. Songs already in
  the library are corrected on the first launch after the update.
- **Fixed** Songs no longer lose their tags and play counts when the system's media library doesn't answer
  or is being rebuilt, or when the memory card they are on is out. They stay in the library, and leave it
  only once their files are really deleted or hidden from music apps.
- **Fixed** Artists separated by commas are now told apart, as in "Taylor Swift, Ed Sheeran": each can be
  tapped in the player and is found by search. Names with a comma of their own stay whole, such as Earth,
  Wind & Fire and Tyler, The Creator.
- **Fixed** Large libraries take much less memory, and the app no longer crashes when the library changes while
  the settings are open.

### Tags
- **Added** Move to a folder, in the panel of a tag: moves the files of the tag's songs, its sub-tags' included,
  into a new or existing folder inside `Music/`, to pick the instrumentals out of several playlists, say. It
  shows first which folders they come from and how many, and leaves out those you untick. Tags, play counts
  and preset covers stay, and a file never takes the place of another one of the same name. The last move can
  be undone as a whole, right away or later in the same place. Needs Android 11 or later.
- **Added** A tag that comes with the app, "Hidden from Tagi": what the AI is sent about songs with it is up to
  you, and is nothing by default. It is at the top of the Tags tab, and works like your own: put it on single
  songs or whole folders, and use it in mixes and presets. It can't be renamed, deleted or nested, and a
  song with no other tag still counts as untagged.
- **Changed** When you nest a tag, the groups among its parent tags and sub-tags stand out as they do in
  the Mix tab, with a colored border and a group icon after the name.

### Player & lyrics
- **Fixed** The tags page of the player shows the "New tag" button also when there are no tags yet.
- **Fixed** With repeat all on and no song in the queue playable, playback stops after trying each once,
  instead of skipping from one to the next forever.

### Tagi
- **Added** Settings → AI tag helper → Sent to the AI has a third row, for songs tagged "Hidden from Tagi". With
  nothing ticked, nothing is sent about them: whatever Tagi does, it skips them, doesn't use them as
  examples and tells you how many there were, and the player no longer suggests tags for them. Tick some
  information, and only that is sent. When Tagi splits a tag, it can't sort the songs it doesn't see, and
  leaves them to you. The names and song counts of their other tags are still sent, and what was sent
  before a song got the tag can't be taken back.

### Settings & more
- **Added** Back up and restore: Settings → Data → Back up and restore saves your tags, presets, play records and
  settings to one file on the phone, or just those you tick. Before restoring you see when a backup was made
  and what is in it, and choose what to take. Tags, presets and play records are only added to what you have,
  so restoring twice does no harm; settings are replaced. Songs are recognised on another phone too, by their
  place, file or title, and those that aren't there yet get their tags and plays once a scan finds them. The same
  page shows how many are still waited for, and lets you stop waiting. The AI API key, music, covers and lyrics
  aren't in the file.
- **Changed** Android's own backup and device transfer no longer carry your tags, presets and play records,
  nor do they come back after uninstalling and reinstalling the app on the same phone. Export a backup first.
- **Added** Duplicate songs: Settings → Music library → Duplicate songs lists the songs you have more than
  once, found on the phone by title, artist and length, and always up to date. Songs that are almost
  certainly the same stand apart from those that may be other versions (live, instrumental, sped up…). Tap
  a song to listen and compare; each group marks the copy worth keeping and why. Tick the others yourself,
  or all of the almost certain ones at once, and move them to the system's trash after one confirmation;
  at least one song of each group always stays, and gets the tags and plays of those that go. "Not
  duplicates" hides a group, until another copy turns up or you bring it back. Deleting needs Android 11
  or later.
- **Changed** The settings page is shorter: light and dark, theme color, how presets are shown and the app
  language are now under Appearance, and the player's lyrics, the floating player and the notification under
  Playback and lyrics. Reset to defaults moved to Data. No option was changed or removed.
- **Added** Settings → About → Open source libraries shows each library's copyright notice and license in
  full, also offline, and lists the libraries that come with others too.

## [1.5.0] - 2026-12-24

Zen mode fills the screen, with sessions you arrange yourself, a wall of squares and winter charts; Tagi's
prompts can be edited; and two tags the app keeps itself, "Untagged" and "All songs".

### Tags
- **Added** Two tags the app keeps itself, at the top of the Tags tab: "Untagged" (the songs with
  none of your tags) and "All songs" (the whole library). Their songs update on their own, so a song
  you tag leaves "Untagged". A tap shows their songs in Mix. They can't be renamed, deleted, nested or
  put on songs, and they don't show where you tag songs or in what Tagi sees.

### Mix & presets
- **Added** "All songs" and "Untagged" lead the Mix filter, in a row of their own, each marked with its
  icon. "All songs" can be included; "Untagged" included or excluded. Include "All songs" and exclude
  a tag for everything but that tag, or include "Untagged" to listen only to songs still to tag.
  Presets can use them too.

### Player & lyrics
- **Fixed** With the settings, Tagi, a preset's page or another page open, Back on the player shown
  over it (from the song's notification or the floating player) closed that page underneath and left
  the player open; Back now closes the player first, then leaves the page as usual.
- **Changed** Upright, the small up arrow at the bottom of the player now fades away with the page lines
  at the top, 3 s after the last touch, and comes back with them on any touch. A tap on the hidden arrow
  only brings it back; a swipe up still opens "more". While "more" is open, its down arrow stays.

### Tagi
- **Added** Tagi's prompts can be edited: Settings → AI tag helper → Advanced → Prompts lists what
  Tagi is told for tagging songs (the player's suggestions included), finding songs for tags, tidying
  up tags and suggesting mixes. Change its role and rules in your own words, in any language; the
  parts the app needs to read Tagi's answers stay fixed and show as chips (tap one to read it), and
  values the app fills in, such as `{language}`, are marked. Each prompt can be restored to the
  factory text, which you can also look at, and a button restores them all. Export your prompts to a
  file and import them again, on this phone or another. After the tagging prompt changes, the
  player's suggestions made with the old one are dropped: the song is asked about again while it
  plays when "Suggest while playing" applies to it, or when you tap the button. Resetting all
  settings keeps your prompts.
- **Added** Tagi can suggest 3, 5 or 8 mixes at a time: choose how many on the page of the
  "Suggesting mixes" prompt. The default is 3, as before.
- **Added** Tagi enjoys the music: on the player's tags page, while a song plays and the AI has nothing
  to show, Tagi sways and bobs to the music, and a note floats up now and then. When the music
  pauses it goes back to waiting calmly. Both shapes and both motions have it.
- **Changed** The kaomoji Tagi's face, its z's and its notes now look the same on every phone: they
  are drawn in a font bundled with the app rather than the phone's own.

### Zen mode
- **Added** Arrange a session yourself: the setup page is now a timeline of blocks you add, delete and
  drag into any order. Focus and break blocks each have their own length, music and preset, so a long
  break is just another break; start and end bells go anywhere, each with its own sound; a loop goes
  round the blocks inside it 2 to 12 times. Each block is one row, and a tap opens it for editing. A
  deleted block can be brought back with Undo, and the button at the top restores the default flow.
  Your setup from before comes over as it was. TalkBack users can move blocks with actions.
  - The number of rounds is now how many times the whole flow repeats, or no limit. The round a running
    session shows counts its focus phases, those repeated by loops included.
  - Between phases the music fades out, the bells there ring, and the next phase begins; with no bell
    it begins right after the fade. A session still ends with its last focus: the breaks after it are
    left out, and the setup page marks a break that would never come. When a break follows a loop, it
    takes the place of the last break in the loop.
  - Ending a session early rings the next end bell of the flow; without one, the music just fades out,
    and the question before ending says so.
- **Changed** A running session now fills the screen, like the full player: it rises from the bottom,
  without a top bar, and hides the status bar. Drag it down or press Back to return to the page you
  were on; the session goes on. Only the picture shows until you touch the screen; then lines at the
  top show which page is on and a small up arrow shows at the bottom, and both fade away when left
  alone. Swipe up, or tap the arrow, for the phase, the time left and the song, with the buttons to
  pause, skip and end; swipe down or press Back to fold them away. While the session is paused, a
  pause icon stays in the arrow's place.
- **Added** "Keep the screen on", with the buttons: the screen stays on while the session shows, except
  while it is paused. Off by default; your choice is kept.
- **Added** Change the music during a session: swipe up and tap the preset's name to give the current phase
  another preset, or no music; a quiet phase can be given one too. The old music fades out and the new comes
  in while the timer runs on; while the session is paused, the new preset waits until you resume. The
  phase keeps it each time the session comes round to it again. Other phases, and your setup, stay as they are.
- **Added** Swipe sideways on a running session for another page: the phase, the digits in their
  ring, Tagi and the song as before, or nothing but a wall of squares like a contribution graph,
  filling the screen and filled row by row. Each square is an equal share of the phase: the filled ones
  take the theme's colour (another one in a break), the one filling deepens to it, and the wall is
  full as the phase ends; skip one, or end the session, and the rest of it fills in quickly. Between
  phases, the wall clears square by square for the next one. Over the wall, "25 contributions in this
  session" counts your minutes of focus so far; under it, the phase and round and a "Less … More"
  legend. That text is in English whatever the app's language, as on a contribution graph; TalkBack
  reads it in yours. The page you leave stays for next time.
- **Added** Another page past the wall, after the nine-nines charts (九九消寒图) once used to count the
  81 days of winter: a branch of plum blossoms on silk, or the nine characters 亭前垂柳珍重待春風 in outline
  on rice paper. Tap the picture for the other one, which spreads from your finger like ink into paper;
  the one shown last is there again next time. Each fills the screen, with nothing but the picture. The
  81 petals, or the 81 strokes in the order they are written, take on vermilion one by one, each an equal
  share of the phase, and the last is coloured as the phase ends. Silk, paper and ink follow light and dark mode.
- **Added** Tap the digits to count up instead: the time gone in the phase rather than the time left,
  with the ring filling instead of emptying. Phases last as long either way, and your choice is kept.
- **Added** Tagi meditates through a focus phase, eyes shut, breathing slowly, with or without music.
  In a rest it sways to the music, even when none plays, and while the session is paused it waits
  calmly. It changes once a new phase begins, not with the music fading around it.
- **Added** Under its title, the setup page now shows how long Zen mode has run in all, breaks included
  ("12 h 34 min in all"). Time paused doesn't count, and a phase you skip or a session you end counts
  for as long as it ran. It counts from this version on.
- **Fixed** At a change of phase the page no longer flashes the next phase for a moment before the
  fade and the bell: the phase, the ring and Tagi stay on the phase being left until the next one
  begins.
- **Fixed** In dark mode, the Zen notification's own lines (the phase, the countdown and the note) were
  dark on the dark background on some phones, such as Flyme; they are now light, like other
  notifications.
- **Fixed** With the Zen page open, tapping the song's notification now shows the player over it;
  Back returns to the Zen page.
- **Fixed** With shuffle on, a phase's preset now starts from a random song the first time in a session,
  as playing a preset does, rather than from its first song. When it comes back later in the session
  it goes on in the same shuffled order, so the songs you have heard don't come back until the preset
  has played through, and a preset that runs out during a phase is reshuffled and starts again from
  another random song. With shuffle off it starts from the first song and goes on where it was left,
  as before.

## [1.4.0] - 2026-12-08

Zen mode, Tagi suggesting mixes and sorting songs into your tag tree, and a panel for each tag.

### Songs
- **Added** Shuffle, a new sort order for the songs, the Mix and the preset pages, last in the sort
  menu. Each time the app is opened the order is a new one, and it stays put while you listen, even
  as songs are added or played; choose Shuffle again to reshuffle. The Songs tab starts each new
  order from the top.

### Tags
- **Added** A tap on a tag opens its panel: its name, song count and covers, then what can be done
  with it.
- **Added** Add or remove a tag for whole folders, from the tag's panel: pick folders of your library
  (each one includes its subfolders and shows how many of its songs have the tag), then add it to all
  their songs or take it off. Only songs in the library scope are changed. Removing leaves songs that
  have the tag through a sub-tag as they are. It can be undone.
- **Added** "View this tag's songs" in the tag's panel opens Mix with that tag alone; the combination
  it replaced can be brought back.
- **Changed** Swiping a tag aside now shows only rename and delete; Tagi's song finding and nesting
  moved to the tag's panel. A parent tag folds and unfolds by a tap on its folder icon.

### Player & lyrics
- **Added** Word-by-word highlight for the single lyric lines, each with its own switch, on by
  default: "Word-by-word highlight on the single line" in the player lyrics settings, for the line
  under the cover and the one atop the queue and tags pages, and "Word-by-word highlight" in the
  floating player settings. For lyrics timed word by word, the line lights up as it is sung, like the
  scrolling lyrics; a line too long for its space scrolls along with the singing instead of round
  and round. The floating player sweeps the original only: with "Original and translation" the
  translation shows lit, and the line moves on to it once the original has been sung.
- **Changed** The page lines atop the full player fade out after 3 seconds without a touch and come
  back as soon as you touch the screen; a tap where they were only brings them back. With TalkBack on
  they stay.

### Tagi
- **Added** Tagi suggests mixes: the sparkle button at the top of Mix asks for three combinations of
  your own tags, for what you'd like to hear (a rainy day, running…) or just from your library. Each
  shows its name, tags, why it fits and how many songs it gives; listen to it right away (Mix
  switches to it and plays it from the first song; the combination it replaces can be brought back)
  or save it as a preset. "Other ones" asks for three more. Only your tags, their song counts and
  some titles and artists are sent to the AI. How hard it thinks is set under "Suggesting mixes" in
  the AI settings (Balanced by default).
- **Added** In the songs Tagi suggests tags for, a long press on a tag that changes leaves just that
  change out, and it can be undone.
- **Changed** Tagi's songs page picks the songs from a tree: "All songs" at the root; under it this
  song, now playing and "Untagged", then your tags with their song counts (parents fold away). All
  songs and Untagged work as before. Check one or more tags, a whole group or parent tag at once, and
  Tagi sorts your songs into them, each into the most specific tag that fits (a song in two languages
  may get both); a song carrying a parent tag may be sorted into one of its children, which then
  takes the parent's place. "When applying" now comes first; finding songs for tags only adds tags.
  Tagi's song finding in the tag's panel now works for groups too, with the tags under them checked.

### Zen mode
- **Added** Zen mode, a focus timer: the meditation button atop the Presets tab opens it. A round is
  the opening bell, focus, the closing bell and a break; 4 rounds by default, or no limit.
  - Set it up on a timeline of cards: how long focus and break last (50 and 10 minutes by default;
    − and + go by 5 minutes and keep going when held, a tap on the number lets you type 1 to 180),
    whether each plays music and from which preset (in your sort order, shuffled with Shuffle), and
    each bell: on or off, the built-in one (clear for the opening bell, soft for the closing bell,
    made by the app) or a sound of your phone's. It is all kept for next time.
  - Between phases the music fades out, the bell rings, then the next phase's music starts; a preset
    played again later goes on from where it was left. You may change songs as you like, the timer
    goes on.
  - The running page shows the phase and round, the time left in a ring, Tagi sitting calmly and the
    song, with pause, skip and end; the session ends with the closing bell, then the music fades out.
  - It keeps time with the screen off and the app in the background, shown in a notification of its
    own ("Break in 18:42") and in the floating player ("Focus 18:42"); tapping that notification or
    that line of the floating player brings you back to it. On Android 13 and later, the app asks to
    show notifications the first time. If the system stops a session, the app says so the next time
    it opens.

## [1.3.1] - 2026-12-04

Swipe fixes.

### Fixed
- Letting go of the full player halfway through a swipe sometimes left it stuck there instead of
  springing back or closing; the same for swiping between its pages, and for swiping rows aside.

## [1.3.0] - 2026-12-04

The player sideways.

### Added
- The full player turns sideways with the phone (the rest of the app stays upright), full screen:
  the cover on the left, the controls on the right. A tap on the cover shows the lyrics in its
  place; a tap on the current lyric line shows them in the controls' place, beside the cover. Closing
  the player turns the screen upright first.

### Changed
- The player's tags page fades out under the header as it scrolls, like the queue, and the first
  song of the queue is no longer faded.

## [1.2.1] - 2026-12-03

Shuffle fixes.

### Fixed
- While shuffling, playing a preset starts from a random song rather than always its first one.
- A shuffled queue starts with the song played, and turning shuffle on keeps the playing song
  first, so no song of the queue is skipped.

## [1.2.0] - 2026-12-03

Presets as a list, and pinned presets.

### Added
- Presets as a list: all of them under their letters, each with its covers, song count and tags.
  Switch between cards and the list from the Presets tab's header or in the settings.
- Pinned presets: pin one from its page's menu, with a long press on its covers, or by swiping its
  row in the list to the right. Pinned presets come first, under a pin in the A to Z bar.

### Changed
- Clearing a preset's tags asks first.

## [1.1.0] - 2026-12-03

Presets: tag combinations saved as playlists that fill themselves.

### Added
- Presets: saved tag combinations that work like playlists filling themselves, in a new first tab.
  One preset at a time, its covers piled up in the middle; swiping or the A to Z bar (Chinese
  names by pinyin) scatters them upward as the next preset's covers fly in. A tap on the covers
  puts another one on top, which stays as the preset's cover. Each preset has a page with its
  songs, where its tags are edited.
- The Mix tab saves its filter as a preset, and shows the name of the preset it matches.

### Changed
- The app opens on the Presets tab, and Back on another tab returns to it.
- The theme's eight preset colors are now called fixed colors, apart from presets.

## [1.0.0] - 2026-12-02

The first public release.

### Added
- Local music library from MediaStore: chosen folders or all music, incremental rescans, tags read
  with jaudiotagger (title, artists, album, cover, lyrics, sidecar `.lrc` files).
- Tags: nested tags with several parents, group tags, songs tagged from the song list, the player
  or in bulk; the Mix tab filters songs by tags.
- Playback with Media3: background playback, media notification, lock screen and headset
  controls, shuffle and repeat, the queue restored on the next launch.
- Full player: cover colors, synced lyrics (word by word, translations and pronunciations), the
  song's tags on one side and the play queue on the other.
- Search by title, artist and lyrics: words separated by spaces must all be found, phrases in
  quotes are exact. Tap an artist in the player to search for their songs; long-press a lyric
  line to pick words from it ("big bang") and search all lyrics for them.
- AI tag helper (DeepSeek, with your own API key) that suggests tags for songs and for the whole
  library.
- Listening statistics; a theme color following the playing song's cover, a preset or the
  wallpaper; light and dark mode; English and Chinese.
