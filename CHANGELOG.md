# Changelog

## 1.1.0

- A floating pill bar with the three places the app is used in, each with its own job:
  الرئيسية for what the shop is owed and the last movements across every customer, الزبائن for the
  file of names, الديون for every debt and payment in one list.
- الديون filters by currency with one tap, and by customer from a sheet; a movement opens the
  customer it belongs to, and a long press edits or deletes it.
- Adding a debt from الرئيسية or الديون picks the customer first, so a debt can be written without
  walking to his card.
- One floating action per place, above the bar, and the lists keep clear of both so the last row is
  never hidden.
- Settings, the theme and the update check stay in the overflow of the header.

## 1.0.1

- The header is a solid band with a sheen and a soft edge under it, in every theme: nothing reads
  through it when the list scrolls beneath, and the subtitle «دفتر ديون المحل» is no longer clipped.
- The light theme's band is white over the mint page, so it reads as a bar and not a grey stripe.
- A customer's phone number appears once, under his name in the header; the card under it carries
  only the notes.
- The customer's current balance sits above the keypad while a debt or a payment is being written.

## 1.0.0

- The debts file: the shop's total in dollars and lira, how many customers owe something, the last backup
  date, and every customer with his two balances and the date of his last debt. Search in the header.
- The customer card: name, phone and notes, the two net balances with the sum under each figure, and one
  timeline of debts and payments. Adding, editing and deleting a customer, a debt or a payment.
- Adding a debt or a payment: the amount as the hero, a dollars / lira switch, the date from the app's own
  calendar in DD/MM/YYYY, an optional note, and the app's own number pad with `00`.
- Three themes: dark, pure black for OLED, and light. Arabic interface, RTL, Western digits with thousands
  separators.
- Backup: export the whole file and import it back. Importing only adds, never overwrites.
- The app checks its own GitHub releases on every open and offers a newer build.
