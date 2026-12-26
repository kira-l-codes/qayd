# قيد — Qayd

A small Arabic-first debts ledger for Android, made for one shopkeeper in Lebanon who runs his shop from
his phone. He writes down what a customer owes him, records the payments as they come, and the app keeps
each customer's balance in dollars and in lira, side by side, never converted.

Everything stays on the phone: no account, no cloud, no server. A backup goes out as one file he keeps
wherever he likes, and comes back the same way.

## What it does

- **The debts file** — the screen he opens at the counter. One card at the top: what the whole shop is owed
  in dollars (the hero figure) and in lira, and how many customers still owe something. Under it the list of
  customers, each with his two balances and the date of his last debt, and one mint pill to add a customer.
  Search in the header.
- **The customer card** — his name, phone and notes, the two net balances side by side with the sum each came
  from written under it (`1,300,000 − 700,000`), then one timeline: debts and payments in date order, the
  payments mint rows coming down.
- **Adding a debt or a payment** — the amount is the hero, a dollars / lira switch under it, the date in
  DD/MM/YYYY from the app's own calendar, an optional note, and the app's own number pad with `00`.
- **Editing** — a customer, a debt or a payment can be changed or deleted; a row is edited by long-pressing it.
- **Backup** — export the whole file to wherever he wants, import it back. Importing only ever adds: a record
  already on the phone is never overwritten, so bringing an older copy back cannot undo newer work.
- **Updates from inside the app** — it checks its own GitHub releases on every open and offers a newer build.

## Design

Material 3 Expressive, in the language of the app Kira pointed at (Morphe Manager): a glass header the list
runs under, spring motion, large tabular figures, floating mint pills instead of a bar glued to the bottom,
and one accent. Dark first, a pure-black theme for OLED screens, and a light theme for a bright counter.
The lira keeps a warm sand tone so the two currencies stay apart without a second accent. Arabic interface,
RTL, Western digits, thousands separators.

## Data

Two JSON files in the app's own folder: `qayd.json` (customers and entries) and `settings.json` (the theme and
the date of the last export). A write goes to a temporary file and is put in place with a rename, the previous
file is kept as `.bak`, a file that cannot be read is never written over, and a file written by a newer version
is left alone. If the file is damaged, importing a backup repairs it and the damaged file is kept aside.

## Build and test

```
gradle :app:testDebugUnitTest    # money maths, the file, the backup, and every screen rendered in the JVM
gradle :app:assembleDebug
```

The screen tests run on Robolectric and write a picture of each screen to `app/build/screenshots`, so a build
shows what the app looks like without a phone. Releases are built by `.github/workflows/release-apk.yml` and
published as signed APKs on GitHub Releases.

## Repository

One `main` branch. The repository is public so the in-app updater can read its own releases without a token;
the signing key lives in the repository's secrets, never in the code.
