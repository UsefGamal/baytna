# UI/UX rules for Baytna (Android, Jetpack Compose)

A short version of the mobile UI/UX rulebook, translated for a native Compose app. Web-only items (CSS, `env()`, axe, WebView zoom) apply only in spirit.

## Check before shipping any screen

1. **Where it lives.** Five bottom tabs maximum (Home, Diary, +, Roof, Family). A new feature goes on Home, inside a tab, or in Family, never into a sixth tab.
2. **One primary action** per screen. Other actions are text buttons or top-bar icons.
3. **Phone first.** Works at 360, 390 and 412 dp, in English and Arabic (RTL), light and dark, and at 130% system font size. Long Arabic strings must wrap or ellipsize, never clip.
4. **Touch targets 48 dp or more** (Material minimum). Use `IconButton` or pad custom tappables with `Modifier.size(48.dp)` around a smaller visual.
5. **Insets.** The app is edge to edge. `MainScaffold` pads and consumes system bars, so screens must not add status-bar or navigation-bar padding again. Screens outside the scaffold use `safeDrawingPadding()`.
6. **Contrast 4.5:1** for text in both themes. All colors live in `ui/theme/Theme.kt` (Evergreen tokens, plus the optional Nile tokens chosen in Settings > Appearance) and `ui/theme/CategoryPalette.kt`; screens never hardcode hex values, and category colors never signal income or expense. Light-theme finance colors (income, expense, warning, transfer) and `primary` were picked to pass on the background, cards and `surfaceContainerHigh`. Check new colors before using them for text.
7. **Never color alone.** Pair color with a sign, label, icon or tick (amounts carry +/−, budget warnings carry a label, the selected color swatch shows a tick).
8. **Every icon button has a `contentDescription`.** Decorative icons next to text use `null`.
9. **Icons come from `Ph`** (`ui/house/Phosphor.kt`), never from Material. Directional ones are built with `mirrored = true` so they flip in Arabic. No literal arrows like "‹" in text.
10. **Strings live in `strings.xml` and `values-ar/strings.xml`.** Language names ("English", "العربية") are the only literals.
11. **Buttons are verbs** in sentence case ("Set date", "Save", "Remove"), not "OK".
12. **Destructive actions confirm and name what goes**, for example "Delete Groceries · EGP 250?". Prefer a restore path where one exists (deleted transactions can be restored).
13. **Empty states say what to do** ("No transactions this month. Tap + to add one.").
14. **Be liberal in input.** Amounts accept Arabic-Indic digits, "," or "." or "٫" as the decimal separator, and "," as a thousands separator ("1,250.50"). See `MoneyParser`.
15. **Numbers must never look wrong.** Cap progress bars, keep transfers out of cash flow, and test the maths in `:domain`.
16. **Nothing tappable that does nothing.** A chip or row that looks pressable must navigate or act.
17. **Screen readers.** Screen titles (`SubScreen`) and card titles (`SectionCard`) are headings, so TalkBack can jump between them. A label with a switch is a `SwitchRow` (one toggleable row, read as "label, switch, on"); a switch inside a list row gets the row's name as its description. Charts give each bar group a spoken summary with the numbers.
18. **Motion explains, never decorates.** Use the helpers in `ui/Motion.kt` (`animatedFraction` for bars, `RollingText` for amounts that change, `sharedCard` for card-to-page, `rememberConfirmHaptic` for one tick after a save). Screens add no custom durations; springs live in `Motion.kt`. Material components take their springs from the theme's `MotionScheme` (expressive; standard when motion is reduced). When system animations are off (`rememberReduceMotion()`), everything shows its end state at once, and hidden amounts never animate.
19. **One answer per section.** Pages start with a colored top (`PageBar` or `PageTop`); below it, `SectionCard` sections lie flat on the paper with a line between them, and only a tinted section is a card. One large number (`HeroAmount`), up to three small ones (`MiniFigure`), and the rest one tap away in a `DetailsSheet` or a page. Two levels at most.
20. **State is a tag.** `StatusTag` pairs an icon with a word and is not tappable. Chips are for choices.
21. **Short notes.** A visible note has up to 12 words. Longer help goes behind an `InfoButton`. Warnings, errors, overdue amounts and what a field needs stay visible.
22. **Whole pounds in summaries**, exact piastres in details (`money(whole = true)`).
