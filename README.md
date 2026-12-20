# Compass

An Android compass. A compass rose turns with the phone under a fixed marker at the top, and the direction the phone is facing is shown large in degrees with its compass point beside it (e.g. **247° WSW**). No ads, no tracking, and no network access. The only permission is approximate location, used to correct for magnetic declination.

<img src="docs/screenshot.png" alt="Heading 247° WSW, true north, with the compass rose" width="260"> <img src="docs/no_location.png" alt="Without location: magnetic north, with a note saying so" width="260"> <img src="docs/calibrate.png" alt="Low compass accuracy: tap to calibrate" width="260">

<sub>Rendered off-device (no real sensors), at 40° N 105° W.</sub>

- **Heading** in whole degrees and as one of 16 compass points (N, NNE, NE … NNW).
- **Compass rose** with degree ticks, numbers every 30°, and N in red. The orange marker at the top is the way the phone faces. When true north is showing, a small blue mark on the rim shows where magnetic north is.
- **Steady readings**: uses the phone's fused rotation sensor (or the accelerometer and magnetometer if it doesn't have one), smoothed so the number doesn't jitter but still follows a real turn quickly. It works with the phone flat or held upright: flat, the top of the phone points the way; upright, the back camera does.
- **Calibration prompt**: when the phone reports the compass accuracy as low or unreliable, a banner appears; tap it for figure-8 calibration help with the accuracy shown live.
- **True or magnetic north**: true north by default. The phone's location (one approximate fix, remembered) gives the magnetic declination from the World Magnetic Model built into Android, so it works offline. Tap **Magnetic** to show magnetic north instead; the choice is remembered. If location isn't allowed or isn't known yet, it shows magnetic north and says so.
- A small **ⓘ** in the corner shows the version and a link to [github.com/solutions418](https://github.com/solutions418).

A phone compass is thrown off by metal, magnets, speakers, cars and phone cases with magnetic clasps. If the reading looks wrong, move away from them and calibrate.

## Install

1. On your phone, open the [latest release](https://github.com/solutions418/compass/releases/latest) and download `compass-*.apk`.
2. Open the downloaded file. Android will ask you to allow your browser (or Files app) to install unknown apps. Allow it for that app, then go back and tap **Install**.
3. If Google Play Protect warns that it doesn't recognise the app, choose **Install anyway**. It only says this because the app isn't from the Play Store.
4. On first launch, allow approximate location for true north (or decline and use magnetic north).

Requires Android 10 or newer. Portrait only.

## Build from source

Needs JDK 17+ and the Android SDK (platform 36).

```
./gradlew testDebugUnitTest assembleRelease
```

The tests check the heading maths (flat, upright and in between, wrap-around at north, smoothing, the compass-point names) and render the screens off-device with Robolectric into `app/build/screenshots/`.

## License

GNU GPL v3. See [LICENSE](LICENSE).
