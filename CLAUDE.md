# Rules for this repo

- Everything the owner decided for the iPhone app counts here too: read `CLAUDE.md` in `car-widgets-ios`. Change rules, scenes and texts in both apps together.
- The app is called Carglance, `com.carglance.app`. The package name can never change once it is on Google Play.
- $4.99 a month or $19.99 a year, no trial. One subscription `plus` with a monthly and a yearly base plan. Live sky stays free.
- Weather comes from MET Norway (owner accepted their terms Dec 29, 2026), only in `Weather.kt`. Name in every request, credit next to the weather, respect `Expires`, never the same moment on every phone. The place is rounded to 0.1 degree and asked for only after a tap.
- No server, account, ads, tracking or paid service. New libraries need a reason. Backups are off, as the privacy page says.
- No prices, ads or upgrade messages in widgets. No car makers' logos. Never the owner's name or email.
- Don't promise the car screen: Google shows phone widgets in Android Auto only to some people so far.
- Widgets tick by themselves (TextClock, Chronometer). Don't add exact alarms: Google Play allows them only for alarm clocks and calendars.
- The signing key never goes into this repo. Submitting to Google Play needs the owner's go-ahead.
- When the saved file changes shape, raise `Setup.VERSION`, keep reading old files, and keep a test that opens one.
- Every text goes through `t()`, in English.
- A failing check is fixed, never skipped.
