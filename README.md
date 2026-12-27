# CT Launcher

A free home screen for Android car head units, designed around the Lexus CT200h. It puts your speed, map, music, trip and fuel on one screen with large, easy to hit buttons.

**[Download the latest APK](https://github.com/Shaxadhere/CarLauncher/releases/latest/download/CT-Launcher.apk)** · about **9 MB** · Android 7.0 or newer · no account, no ads

![CT Launcher dashboard with the fuel gauge, speed, car and map](docs/dashboard.png)

## What it does

- **Drive:** GPS speed, compass, speed alert and a trip computer
- **Map:** search for a place, save places like Home and Work, see the route, then start guidance in your navigation app
- **Music:** controls and song details for Bluetooth and music apps
- **Fuel:** level, range, average and a log of every fill, in litres
- **Voice:** a welcome with the weather and where you are, spoken destinations, and comments when you speed
- **Lights:** the car on screen shows your headlights if your head unit shares them, with reminders by day and night
- **Yours to change:** your name and photo, km/h or mph, and the buttons in the bottom bar

| Fuel log | Bottom bar editor |
|---|---|
| ![Fuel log](docs/fuel.png) | ![Bottom bar editor](docs/bottom-bar.png) |

## What you need

- A head unit running **Android 7.0 or newer** with an ARM processor, which most have. This is an app for the head unit itself, not for Android Auto or CarPlay.
- A landscape screen. 1024×600 and 1280×720 have been tested.
- GPS for speed, trips and fuel range.
- Internet, such as your phone's hotspot, for the map, search, routes and weather. The rest works offline.

## Setup

Do this while parked. It takes about 10 minutes.

### 1. Get the APK onto the head unit

Pick whichever is easiest.

**A. Download it on the head unit**

1. Connect the head unit to Wi-Fi or your phone's hotspot.
2. Open its browser and go to `github.com/Shaxadhere/CarLauncher/releases`.
3. Under the newest release, tap **CT-Launcher.apk**.

**B. Use a USB stick**

1. On a computer, download [CT-Launcher.apk](https://github.com/Shaxadhere/CarLauncher/releases/latest/download/CT-Launcher.apk) and copy it to a USB stick. If the head unit can't read the stick, format it as FAT32. Formatting erases everything on it.
2. Plug it into the head unit and open the **File Manager** or **Files** app.
3. Open the USB drive and tap **CT-Launcher.apk**. If it won't open from there, copy it to the internal storage first.

An SD card works the same way if your head unit has a slot.

**C. Use Diawi for a shorter link**

[Diawi](https://www.diawi.com) is a separate service that hosts an APK for a short time. It's handy when typing on the head unit is a pain.

1. On your phone or computer, download the APK, then upload it at [diawi.com](https://www.diawi.com).
2. Open the link it gives you in the head unit's browser and tap install.

You don't need an account, but free links expire quickly and only allow a few installs. Check Diawi's site for the current limits. Only open links you made yourself or got from someone you trust.

### 2. Install it

1. Tap the APK, then **Install**.
2. If Android blocks it, tap **Settings**, turn on **Allow from this source** for your browser or file manager, go back and tap **Install** again. On older units it's **Settings > Security > Unknown sources**.
3. If Play Protect warns that it doesn't know the app, that's because it isn't from the Play Store. You can choose to install anyway.
4. Open **CT Launcher**.

### 3. Allow permissions

Android asks for some of these when you first open the app. The rest are in the app's **Settings**, the gear in the bottom bar.

| Permission | Why | Where |
|---|---|---|
| Location | Speed, map, trips, fuel range and weather | Asked at first start. Choose **While using the app** and **Precise** |
| Nearby devices (Android 12+) | Bluetooth status | Asked at first start |
| Notification access | Song details, music controls and the notification count | **Settings > Music and notification access** |
| Display over other apps | Opening by itself when the car starts | **Settings > Allow opening when the car starts**. Not shown if it isn't needed |
| Microphone | Speaking a destination | Asked when you first tap the mic |

**Is notification access greyed out?** Android 13 and newer can block it for apps installed from a file. Try to turn it on once, then open Android's **Settings > Apps > CT Launcher**, tap the **⋮** menu, choose **Allow restricted settings** and try again.

### 4. Make it the home screen

1. In the app, go to **Settings > Make this the home screen**.
2. Choose **CT Launcher**, and **Always** if Android asks.
3. Press the head unit's Home button to check.

Some head units don't let you change the home screen. If so, leave **Settings > Open when the car starts** on, and the app can open by itself instead.

### 5. Make it yours

1. **Name and photo:** at the top of **Settings**. Change the name first, because the default is the author's.
2. **Units:** km/h or mph, °C or °F, and km/L or L/100 km.
3. **Fuel:** set your tank size in **Settings**, then open **Fuel** and slide the gauge to match your car's.
4. **Voice:** in **Settings > Voice sound**, tap each option and keep the one you can hear.
5. **Headlights:** switch them on and off once. If the car on screen doesn't follow, use **Settings > Car lights and indicators > Start**.
6. **Bottom bar:** choose your buttons in **Settings > Bottom bar**.
7. **Places:** tap **Home** or **Work** on the map to save an address.

## Updating

Install the new APK over the old one. Your settings, places and fuel log stay. Uninstalling deletes them.

## If something doesn't work

| Problem | Try this |
|---|---|
| "App not installed" | Check that the head unit runs Android 7.0 or newer and has free space, then download the APK again |
| Speed stays at 0 | Allow location, turn GPS on, and wait a few minutes with a clear view of the sky |
| Music shows "Nothing playing" | Turn on **Settings > Music and notification access** |
| No voice | Check **Settings > Speech**. If it says there's no speech app, install Google's *Speech Recognition & Synthesis*. Then try each **Voice sound** option |
| It doesn't open with the car | Make it the home screen, or allow opening when the car starts. Some units also have their own list of apps allowed to start |
| Headlights don't show | Not every head unit shares them with apps. Try **Settings > Car lights and indicators** |
| Indicators don't show | They need an optional ELM327 OBD adapter, and it may not work with every car |
| You want your old home screen back | Choose it in Android's **Settings > Apps > Default apps > Home app**, or uninstall CT Launcher |

Still stuck? [Open an issue](https://github.com/Shaxadhere/CarLauncher/issues) with your Android version and a photo of **Settings > Head unit report**.

## Good to know

- **Testing:** releases are tested on an emulator. Head units differ a lot, so some features may not work on yours.
- **Fuel level and range are estimates** worked out from GPS distance. Trust your car's own gauge.
- **Privacy:** there's no account and no tracking. Your settings, places and fuel log stay on the head unit. To show maps, weather, places and routes, the app sends your location and searches to the services below.
- **Safety:** set things up while parked, and keep your eyes on the road.

## Build it yourself

You need a recent Android Studio, or a JDK and the Android SDK.

```bash
./gradlew :app:assembleDebug
```

The APK appears in `app/build/outputs/apk/debug/`. Debug builds are for 64-bit ARM only. They're signed with a different key, so uninstall the released version before installing one.

## Credits

- Maps: [OpenFreeMap](https://openfreemap.org) and [MapLibre](https://maplibre.org), with data © [OpenStreetMap](https://www.openstreetmap.org/copyright) contributors
- Search: [Photon](https://photon.komoot.io) · Routes: [OSRM](https://project-osrm.org) and [Valhalla](https://valhalla.github.io/valhalla/) · Weather: [Open-Meteo](https://open-meteo.com)
- Head unit light signals: learned from [Dashwheel](https://github.com/deviloufr-ai/Dashwheel) and [CarLink](https://github.com/F-e-n-y-x/CarLink)

This is an independent project. It isn't made or endorsed by Lexus or Toyota, whose names and logos belong to them.
