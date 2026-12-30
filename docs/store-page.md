# Google Play page (draft)

Nothing here is submitted. The owner approves it first. Say only what the Android app does: no car screen, no self-starting drives.

**App name (30):** Car Widgets: Carglance
**Short description (80):** Your own car as a Home Screen widget, with the time, dates, drives and parking.
**Category:** Personalization

## Full description
Put your own car on your Home Screen.

Choose one photo. Carglance cuts out your car on your phone and turns it into a widget. Your photo is never uploaded.

LIVE SKY, FREE
Your car stands under a sky that follows the time of day: dawn, day, sunset, dusk and night. It changes by itself, also with the app closed.

FREE
• A widget with your own car, the time, the date and its name, in 5 scenes and 6 glow colors
• A clock that fills through the day
• 1 date to remember, such as your registration. It counts the days and says when it is late
• Drive: one tap shows how long you have been driving and when to take a break
• Parking: your spot and the time left on the meter
• No ads, no account, no time limit

PLUS
• 15 more scenes, such as an ocean road, a showroom and a snow forest, and 7 more clock styles
• Weather: your car in the weather outside, how warm it is and what changes next. When it rains or snows, it does so on the widget too
• 20 dates: registration, insurance, oil change, inspection, trips
• 20 photos that take turns, one an hour
• Car card: your next service, tire pressure, fuel and height, at a glance
• A color for each widget
• 1 new scene and 1 new clock style every month
Try all of it in the app before you pay.

Plus is paid by the month or by the year. It renews until you cancel in Google Play. When it ends, your photos stay and the free widgets keep working.

Needs Android 12 or later. Weather data from MET Norway, CC BY 4.0.

Terms: https://jobcatcherapp.com/terms/carglance-android
Privacy: https://jobcatcherapp.com/privacy/carglance-android

## Subscription
One subscription, `plus`, with two base plans that give the same thing. No trial. Monthly $4.99, yearly $19.99.

## Data safety (check against Google's form when it opens)
- Approximate location: sent to MET Norway for the weather, only after a tap on Show my weather, rounded to 0.1 degree. Not used for ads or tracking. The internet address goes along, as with any website.
- Photos and everything typed stay on the phone. Google Play handles payments.
- Encrypted on the way. Everything can be deleted in Settings.

## Pictures
Every push takes the phone's screens on a simulated Android 14 (`StoreScreens`, in the result `phone-android-14` under `store`) and draws the tiles (`StoreTiles`, in `app/build/pictures/store`). `node store/pictures.mjs <screens> <tiles> <photo> <icon> <out>` lays out 8 phone pictures (1080 x 1920), the banner (1024 x 500) and the icon (512). Google allows no prices or offers in pictures, so they never say "free".

## Before it goes in
- The Android pages are live (Dec 30, 2026): privacy, support and terms, each ending in /carglance-android.
- Google's reviewers get Plus with a code: Settings, press and hold "Your version". The code itself is not in this repo, only its fingerprint.
- `RealPhoneTest` has to pass on simulated phones. It passes on Android 12, 14 and 17 (Dec 30, 2026).
