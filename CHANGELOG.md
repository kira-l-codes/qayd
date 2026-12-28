# Changelog

## 1.5.0

- ربط المحل بالسيرفر: تسجيل دخول من قائمة «قيد» (عنوان السيرفر، الإيميل، كلمة السر)، ومزامنة صامتة عند فتح التطبيق، وزر «مزامنة الآن» مع اسم المحل والمستخدم وتسجيل خروج.
- التطبيق بيضل شغال بلا نت: إذا ما في اتصال، تعديلاتك بتنحفظ على الهاتف وبتروح مع أول مزامنة. اللي على الهاتف بينرفع أول مرة قبل ما ينزل شي منه.
- تعديلاتك من اللوحة أو من جهاز تاني بتنزل على الهاتف تلقائياً، بما فيها حذف الزبائن وحركاتهم.
- الموظف: ما بيعدّل أو يحذف الحركات، وما بيحذف زبون، وما بيغيّر الفئات أو سعر الصرف — هالأشياء لصاحب المحل.
- ملف النسخة الاحتياطية صار يحمل أرقام المراجعة والفهرس؛ النسخ القديمة بعدها تنقرأ عادي.

## 1.4.9

- لا صفحة تبدأ بالعنوان والبطاقتين وحدها بعد اليوم: إذا لم يسع القسم بعد العنوان يُقسَّم بدل أن يُنقل.
  القاعدة: إن كان نقل القسم كاملًا سيترك الصفحة أقل من نحو ثلثها ممتلئة، يُقسَّم القسم ويُكمل في
  الصفحة التالية برأسه ورؤوس أعمدته؛ وإن كان ما بقي لا يتّسع لثلاثة أسطر، يُنقل القسم كاملًا. السطر
  لا يُشقّ، والإجماليات لا تفارق آخر سطر، والتذييل مرة واحدة في النهاية.
- أزرار الكشف أربعة بشكل واحد وحجم واحد: صورة، PDF، نص، حفظ — وزن متساوٍ، ارتفاع واحد، وعناوين على
  سطر واحد لا تُكسر ولا تُقصّ، و«صورة» وحدها باللون الأخضر لتبقى الأبرز.
- سطر الختام في رسالة واتساب صار «شكراً لتعاملكم معنا» بلا شرطة.

## 1.4.8

- الكشف يُضغط إلى صفحة واحدة عندما يستطيع: سلّم التضييق صار أعمق (ستّ خطوات بدل أربع)، ويضيّق أيضًا
  رأس القسم ورؤوس الأعمدة وشريحة الحالة وإجماليات كل قسم، مع بقاء حجم النص كما هو. حساب بتسع حركات
  صار صفحة واحدة.
- اسم الزبون وتاريخ الإصدار صارا يُرسمان داخل المساحة التي يتركها السلّم، فلا يتداخلان مع البطاقتين
  في أضيق خطوة.
- زر «حفظ» بجانب أزرار الإرسال: يحفظ صورة الكشف في صور الهاتف (Pictures/قيد) وملف PDF في التنزيلات
  (Downloads/قيد) عبر MediaStore، بلا طلب إذن تخزين على أندرويد 10 وما بعده، ويؤكد بهدوء «انحفظت في
  الصور وفي التنزيلات».
- صورة واتساب تبقى صورة واحدة مكدّسة بدقة 200 نقطة/إنش، بلا ألبوم.

## 1.4.7

- الصورة التي تُرسل على واتساب تُطبع بدقة 200 نقطة/إنش (1654×2339 لكل صفحة) بدلًا من دقة الشاشة، فلا
  تخرج مبهمة بعد ضغط واتساب. الكشف الطويل يُرسل JPEG بجودة 92 بدل أن يُخفَّض عن هذه الدقة.
- رسالة النص صارت رسالة لا جدولًا: «قيد – دفتر ديون المحل 🧾»، اسم الزبون ورقم حسابه والتاريخ، ثم
  «ملخص الحساب» بالدولار والليرة منفصلين والمتبقي غامقًا، ثم سطر الحالة (⚠️ يوجد مبلغ مستحق أو
  ✅ الحساب مسدد بالكامل)، ثم تفاصيل الديون والدفعات المستلمة لكل عملة، التاريخ مرة واحدة لكل يوم،
  وبلا رصيد جارٍ (ذاك للكشف). لا أعمدة ولا شرطات مكانًا لفراغ.
- الزبون الذي له أكثر من عشرين حركة يُسأل عند «نص»: «مع كل الحركات» أو «الملخص فقط».

## 1.4.6

- الكشف يُقاس قبل أن يُرسم: إذا كان كل شيء — العنوان والبطاقتان والقسمان وإجمالياتهما والتذييل — يسع في
  صفحة A4 واحدة، فالملف صفحة واحدة، لا صفحتان ولا فراغ نصف صفحة.
- لا يُكرَّر التذييل: يظهر مرة واحدة في آخر صفحة. وفي الكشوف الطويلة يظهر «صفحة N من M» في أسفل كل
  صفحة، ورأس مختصر من الصفحة الثانية (اسم الزبون، «كشف حساب — تابع»، رقم الحساب) بلا بطاقات إجمالي
  مكرّرة.
- إذا لم يسع في صفحة، يُضيّق التنفّس خطوةً خطوة (فراغات الأقسام، ارتفاع السطر، ارتفاع البطاقة، رأس
  الصفحة، مكان التذييل) حتى أضيق حدٍّ يبقى مقروءًا مطبوعًا، ثم تُقسَّم الصفحات عند الضرورة فقط. لا
  يُصغَّر النص ولا يُشدّ المحتوى لملء صفحة.
- القسم الذي يسع في صفحة لا يُشقّ: ينتقل كاملًا بعنوانه، ولا يفارق آخر سطرٍ إجمالياته، ولا يُكرَّر رأس
  الأعمدة إلا عند متابعة قسم أطول من صفحة.

## 1.4.5

- كشف الحساب صار ورقة حساب مصرفية: عنوان كحلي، اسم الزبون ورقم حسابه الثابت، وتاريخ الإصدار، وبطاقتان
  منفصلتان لإجمالي المتبقي بالدولار وبالليرة لا تُجمعان أبدًا، وحالة الحساب «يوجد مبلغ مستحق» أو
  «مسدد بالكامل».
- كل عملة في قسمها: جدول بأعمدة حقيقية (البيان | النوع | المبلغ | الرصيد بعد الحركة)، وكل سطر يحمل
  رصيده بعده، والدين يزيد (+) والدفعة تنقص (−) في عمود المبلغ، وفي أسفل كل قسم إجمالي الديون وإجمالي
  الدفعات والرصيد النهائي.
- الورقة تُرسم صفحات بحجم A4، وهي نفسها التي تُرى في التطبيق والتي تُرسل صورةً وتُطبع PDF، فلا تختلف
  الشاشة عن الورق. لا يُشقّ سطر بين صفحتين، ولا يفارق آخر سطرٍ إجمالياته.
- الإرسال صار ثلاثة أزرار: صورة، PDF، ونص. العملتان تبقىان دقيقتين بلا تحويل، ولا سعر صرف على الورقة.

## 1.4.4

- The word «قيد» in the opening is a picture now, not text. Text could measure narrower in the app
  than it drew on the phone, so the container clipped the last letter; an image cannot wrap, cannot
  be clipped by a narrow box, does not grow with the phone's font size, and scales down to fit
  whatever screen it is on.
- The opening is otherwise unchanged: the mint rule drawn by the pen tip, the glint, «made by kira»,
  the hold counted from the last element, and the finished state as the state it starts in.

## 1.4.3

- The opening no longer writes the word letter by letter. «قيد» is drawn whole from the very first
  frame, so no phone can ever catch it half written; what moves is the mint rule under it, drawn
  leftwards by a small pen tip, then the glint and «made by kira» arriving on the finished word.
- The hold is counted from the moment the last element has arrived, not from the launch, so a slow
  phone cannot cut the opening short, and the finished screen is the state it starts in: the
  animation only adds motion to a word that is already complete.

## 1.4.2

- The opening word is written whole inside the first second: the reveal ends decisively at about
  950ms, the last letter is uncovered completely, and then the finished word holds still with the
  mint line and «made by kira» for the rest of the opening.
- The balance box on the customer card is tidier: each currency in its own block with its heading,
  the three labelled figures lined up in a row, and one approximate line under them that carries the
  combined total in dollars and in lira at his own rate. The exact figures stay the truth, and the
  line is absent until a rate is set.
- The home card is built the same way: two currency blocks with their headings and figures, the
  «مديونون» count sitting beside the title where it reads as deliberate, and the same approximate
  total in both currencies.
- The number keypad ticks like every other button, and the tick now runs through the whole app:
  every key, chip, pill, row and sheet action sounds, with one warmer note for the confirming
  actions (saving a debt, a payment, a customer, and deleting). The sound is always on and follows
  the phone's silent mode; the «أصوات اللمس» switch is gone from the settings.

## 1.4.1

- The opening word «قيد» stays on one line at every font size and on narrow phones: it is set a
  little smaller when the phone's own font is large, never wrapped, and the ink still runs from the
  right edge leftwards with the pen tip at its head.
- Buttons keep the size they had: the floating pills («زبون جديد», «إضافة دين», «تسجيل دفعة») are
  small pills again, and only their label and icon are centred inside them.
- The statement is two tables, one for dollars and one for lira, each with a header row
  (التاريخ | التفاصيل | دين | دفعة | الرصيد), a running balance down the side and a totals row at the
  foot. The picture is a clean white sheet that reads the same printed and in WhatsApp, and the text
  version follows the same columns.
- A new debt opens with no category chosen for him; a debt saved without one shows as «بلا فئة».
- An exchange rate he sets himself in the overflow, used only for one quiet approximate line
  «≈ المجموع $X» beside the exact balances: on الرئيسية, the customer card, the reports summary and
  the debtors list. Nothing is shown until he sets a rate, and the customer statement keeps the two
  exact balances with no conversion.

## 1.4.0

- The opening: «قيد» is written across the screen from its first letter, the ink running out from
  under a small pen tip, then a thin mint line settles under the word with a light glint, and
  «made by kira» comes up under it. About three and a half seconds, once per launch, in the phone's
  own light or dark, drawn over the app that is already built behind it.
- التقارير has its own place on the bar as a fourth destination: what is owed in both currencies and
  how many owe it, what was collected this month, the debts grouped by category, the five customers
  who owe the most, and six months of new debt against payments, each currency against its own
  scale. A period filter switches between this month, the last three months and everything.
- The statement gives each currency its own block with its own three figures, in the picture and in
  the text, so dollars and lira can never be read as one line.
- Every movement row now says what it is and what it was for: «دين · أجهزة», «دفعة · —».
- A light tick under the finger on every button and on the bar, and a short note when a debt, a
  payment or a customer is saved. Silent when the phone is, and a switch in the overflow to turn it
  off.
- Button labels and their icons sit centred as one group on every button.
- The customer count on الزبائن is written once, under the title, instead of twice.

## 1.3.0

- A statement for every customer, ready to send: one tap on his card opens the account, and it goes
  out on WhatsApp as text or as one clean picture, with every debt and every payment dated and the
  three figures in both currencies.
- A promise-to-pay date on the customer card («وعد الدفع»), and a card on الرئيسية showing how many
  promises have passed and how much those customers still owe; tapping it lists them, longest wait
  first, and opens the customer.
- A category for each debt (أجهزة، قطع، سلفة، تصليح to start), chosen on the entry screen, the last
  one used offered first, the list edited under «فئات الديون» in the overflow, and «التقارير» grouping
  every debt by its category in dollars and lira.
- Search from the top of الرئيسية and الديون: one tap on the magnifier and he is in the file typing a
  name or a phone number.
- Everything from 1.2.0 stays as it was, and a file written by 1.2.0 opens with every customer and
  movement in place.

## 1.2.0

- Four notes from testing 1.1.0, fixed together.
- The keyboard no longer hides his work: the sheets rise above it and scroll, the lists shrink into
  the space that is left, and on the entry screen the app's number pad steps aside while he writes a
  note, so the field he is typing in stays visible.
- The small green dot beside «قيد» in the header is gone. Nothing decorative sits next to the name.
- The customer card shows three labelled figures for each currency instead of a line he had to work
  out: عليه what the customer took on credit, دفع what he paid, and الباقي the remaining balance as
  the largest figure in the mint.
- Debts and payments are told apart by colour as well as by sign: a payment is mint, a debt a muted
  clay red, carried only by the figure and the arrow on a neutral row, with the + and − kept so the
  direction never rests on colour alone.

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
