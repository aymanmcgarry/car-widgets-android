# Carglance for Android

Turns a photo of your car into widgets for the Home Screen. The iPhone app lives in `car-widgets-ios`; rules, scenes and prices are the same in both.

- `Model.kt` the rules and saved files. `Scenes.kt` the places behind the car. `Faces.kt` draws the widgets. `Widgets.kt` puts them on the Home Screen.
- `PhotoMaker.kt` cuts out the car on the phone, with Google's MediaPipe model `magic_touch.tflite` (Apache 2.0). `Weather.kt` asks MET Norway. `Purchases.kt` talks to Google Play.
- `Screens.kt` every page, `Pieces.kt` what they are made of, `AppModel.kt` what they change.
- Tests: `./gradlew :app:testDebugUnitTest` checks the rules and draws every widget and page into `app/build/pictures` and `app/build/screens`. Every push also runs `RealPhoneTest` on simulated phones with Android 12, 14 and 17 (`.github/workflows/check.yml`).
- `./gradlew :app:bundleRelease` makes the file for Google Play. It is signed outside this repo.

The Sora font is under the SIL Open Font License (`licenses/Sora-OFL.txt`). The sample car is a photo by [Bill Abbott](https://www.flickr.com/photos/wbaiv/34522220696/), [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/), with the background and every badge removed. The photos of places are from Poly Haven (CC0). The weather is from [MET Norway](https://api.met.no/), CC BY 4.0.
