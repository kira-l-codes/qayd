# Changelog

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
