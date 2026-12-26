# Decisions

## 2026-12-26 — A separate small app, not a section inside Daftar

The shopkeeper needs one thing at a counter: who owes what. Daftar is a personal budget app with debts as one
section; this is the other way round, a debts ledger with nothing else on the screen. A separate app also keeps
its own update channel and its own data on his phone.

## 2026-12-26 — Two currencies, kept apart, never converted

The same customer may owe dollars for one thing and lira for another, and the street rate moves every day, so a
balance is kept per currency and nothing is ever added across them. The file shows the two totals side by side,
the dollars as the hero because that is the number he quotes first.

## 2026-12-26 — Every amount is stored in hundredths

Dollars and lira are both counted in hundredths of a unit inside the app, so a balance is always the same kind
of number and there is no floating point anywhere in the money. Lira amounts show without decimals unless there
is a fraction, which is how they are written on paper.

## 2026-12-26 — Plain JSON files, not a database

The data is two JSON files in the app's own folder. A write goes to a temporary file and is renamed into place,
the previous file is kept as `.bak`, a file that cannot be read is never written over, and one from a newer
version is left alone. That is less code than a database and easier to reason about when the only real
requirement is that nothing is ever lost.

## 2026-12-26 — Importing only adds

Bringing a backup back adds what is missing and leaves every record already on the phone exactly as it is. It
cannot undo a newer debt or payment by importing an older copy. When the file itself is damaged, an import
repairs it and the damaged file is kept aside as `qayd.json.damaged-<time>`.

## 2026-12-26 — The app's own number pad, with a decimal point

The amount is entered on the app's own keypad, never the phone keyboard, with `00` because the lira is counted
in hundreds of thousands. A decimal point is there as well, because dollars are counted in cents and a debt of
twelve fifty has to be writable.

## 2026-12-26 — Dates in numbers, picked from the app's own calendar

Dates are DD/MM/YYYY everywhere and chosen from a calendar inside the app, one tap and no confirm button. The
month is written as a number, not a name.

## 2026-12-26 — Dark first, with pure black and light

The shop is often used in the evening and the app is dark by default, with a pure-black theme for OLED screens
and a light theme for daylight. One mint accent carries every action and every dollar figure; the lira keeps a
warm sand tone so the two currencies stay apart without a second accent.

## 2026-12-26 — The glass is tint and hairline, not a blurred copy of the list

The header is a translucent surface with a hairline under it that deepens once the list has scrolled beneath
it, rather than a real blur of the content behind it. A real backdrop blur needs a third-party library or a
second copy of the list drawn every frame, and neither earns its weight on a near-black screen where the blur
would hardly show. If the look asks for it later, this is the place to change it.

## 2026-12-26 — Google Drive backup comes after this build

The first version ships with export and import files, which need no account and no permission. Automatic
backup to the user's own Google Drive is the next step, as it was for Daftar and Fawateer, and nothing in this
build waits on it.

## 2026-12-26 — Screens are rendered and driven in the build

Every screen is rendered on the JVM (Robolectric) with a real ledger in it and saved as a picture, and the two
flows that matter — a new customer, and a debt or payment landing in the balance — are walked end to end. The
build therefore shows the screens and proves the arithmetic without a phone.
