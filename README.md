# SpendPulse (Android starter)

Kotlin + Jetpack Compose + Room. Open in Android Studio (Koala or newer); it generates the Gradle wrapper.
Run on a real device. Fake an SMS on an emulator with
`adb emu sms send VM-HDFCBK "Rs.250 debited from A/c XX1234 to CAFE"`.

## Design
Dark-first: ink-violet ground (#0C0912), one bold marigold hero block (#FFB323), iris and mint for data.
Motion is functional, not decoration: amounts count up, donut arcs and bars grow in, the nav indicator slides,
and the lock screen fingerprint breathes. All of it is skipped when the system asks to reduce motion.

## Included
- Capture: SMS receiver (bank sender IDs only, OTPs skipped) + notification listener (GPay, PhonePe, Paytm, CRED)
- Parsing + dedup (UTR first, then amount/direction/time window across different sources)
- Security: 4-digit PIN (PBKDF2 hash; PINs made earlier as 6 digits keep working), fingerprint/face unlock (BiometricPrompt), auto-lock after 30 s in background,
  5-attempt lockout, screenshots/recents hidden (FLAG_SECURE) unless allowed in Settings
- Screens: Home dashboard, Activity (search + filters), Budgets, Settings; light and dark themes
- Budgets per category and overall, with an over-budget banner on Home
- Saved category rules ("Always categorize X as Y")
- Excel export, saved or sent via the share sheet, manual cash entry, exclude transfers

## Automatic tracking
- First run: reads the last 90 days of bank SMS from the inbox (Settings has "Scan old messages"; safe to repeat,
  each SMS is imported once)
- New SMS or GPay/PhonePe/Paytm/CRED alerts are parsed instantly; the UI updates live (Room Flow) and a private
  heads-up notification shows the amount (hidden on the lock screen)
- Home shows a setup card if SMS or notification access is missing

## Also in
- Tap any transaction for a detail sheet: recategorize, add a note, split the bill 2–5 ways, or leave it out
- Search across all months, not just the one on screen
- Subscription finder: a merchant charging a similar amount in 3+ months is flagged, with the monthly total
- Safe-to-spend-a-day and no-spend-day counts on Home

## Accounts and cards
Each SMS carries its bank in the sender ID (VM-HDFCBK) and says whether it was an account,
a debit card or a credit card. Home shows one card per account with the month's spend on it;
tapping a card filters every list to it. Notification-sourced payments have no bank, so they
group under "Other".

## Merchant icons
Known merchants show their own icon, fetched from an icon service at display time and cached by
Coil; nothing is bundled with the app. Only the merchant's domain is ever sent, only for the
merchants in `MerchantIcon.kt`, and never for payments to people or unrecognised shops. The
switch is in Settings; turning it off makes the app fully offline again. The coloured initial
stands in while an icon loads and whenever one fails.

## Next
Statement PDF/CSV import, OEM battery onboarding, SQLCipher encrypted DB, WorkManager budget notifications,
real Room migrations (v2 currently uses destructive migration), Play Store SMS permission declaration.
