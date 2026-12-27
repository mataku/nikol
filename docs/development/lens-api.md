# The lens API

A lens's author writes JavaScript and reads the lens guide in `docs/lenses/`; they should not need to know that Nikol draws with Compose. Every name a lens sees follows from that: the functions on `ui`, their options and option values, the events and their payloads, and the functions on `nikol`.

## From the author's side

Judge a change to the API first by what a lens's author would write with it, before how little of Nikol it changes and before whether lenses written earlier keep working. For each way considered, write the lens code it leads to and name where its author would hesitate.

- **One way to do one thing.** When two ways would both work, the author has to choose each time, and lenses copied from one another end up mixed. A click on a part runs the function written on that part (`onClick`) and never reaches the lens's `event`: calling both was considered, since it kept older lenses working, and left out, since every author would have had to decide where a click goes.
- **Put what happens next to what is drawn.** An item of a menu takes its own `onClick` rather than the button taking one function for every item (an `onMenu`), which would match on the item's id as text, where a misspelt id does nothing.
- **A break is cheap while the lenses are few.** Nikol is not public yet and the lenses that exist are its author's, so until it is, one way to write wins over keeping an old way working, and the bundled lenses and the guide move to the new way in the same change. Once other people have lenses, weigh a break against theirs, as "Before adding a name" says for names.

## Options

- **Nikol's own value is the default,** so that the bundled lenses and the user's existing ones look as they did. For example, the space between a `ui.progress` bar's segments was one pixel for every bar, and is now its `gap` option, one pixel unless given.
- **An option is bounded.** Clamp it to a range that cannot break the window, as `gap` is to 0 to 16 dp, and keep each option to what it names, so that a wrong value spoils at most the part that uses it.

## Names

Name a part, an option or an event by the word web frontend and mobile developers already use for it, so that someone who knows HTML and CSS, a web component library, or iOS and Android can guess what it does from the name alone.

- **Look across platforms, not at one toolkit.** Check what the thing is called in HTML, CSS and WAI-ARIA, in widely used web component libraries (MUI, Chakra UI, Ant Design), in SwiftUI and UIKit, and in Android's Material components. Take the word most of them share. For example, the bar of `ui.progress` matches HTML's `<progress>`, and the option that turns `ui.scroll` sideways is `orientation`, as in `aria-orientation`.
- **A Compose name is fine when it is also the common word.** `row`, `column`, `checkbox`, `slider` and `switch` mean the same everywhere. What is ruled out is a name only Compose uses, such as `LazyRow`, `HorizontalPager`, `Modifier` or `Arrangement`, or a word whose meaning comes from Compose, such as `weight` for a share of the space left (CSS calls it `grow`, as Nikol does).
- **One toolkit's own class name is not a common word either,** whichever toolkit it comes from: Windows' `ProgressRing` or AppKit's `NSPopUpButton` are as foreign to most lens authors as Compose's names.
- **Values follow CSS and HTML where they have one:** `start`, `center` and `end` for alignment, `value` for how far a progress has gone, `checked` for a checkbox, `"change"` and `"select"` for events.
- **A concept only Nikol has gets Nikol's own word,** such as `rail`, `age`, `agentIcon` or `reveal`, and the docs say what it is.
- **Keep one word for one meaning across the API.** `share` in `ui.progress` is a segment's part of the whole bar; a fraction from 0 to 1 is `value`, not `share`, even though both are numbers about progress.

## Before adding a name

Say in the design of the change which platforms use the word and how. For example, `ui.circularProgress` is named after MUI's and Chakra UI's `CircularProgress`, Material's `CircularProgressIndicator` and SwiftUI's circular `ProgressView`, rather than Windows' `ProgressRing`, which few web or mobile developers know. When the common word clashes with a name Nikol already has, or when no common word exists, choose with the user rather than alone.

Names already in the API stay as they are even where this rule would pick another, such as `maxLines` (CSS has `line-clamp`) and `ui.spacer` (a fixed space, where SwiftUI's `Spacer` grows), since renaming them would break the lenses people already have. Change one only together with a reason that outweighs that.
