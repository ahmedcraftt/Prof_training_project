# مشروع Last Lecture

A CS student's exam-day morning in Alexandria, made with jMonkeyEngine (Java + Kotlin).
Author: Abdelrahman Samy - https://abdelrahmansamy.com

Flow: start screen -> alarm -> bedroom -> microbus stop (3D minigame) -> microbus ride through the city -> campus.

## Controls

- Start screen: mouse, or Up/Down + Enter. Esc quits.
- Bedroom: WASD / arrows to walk, Shift to run, Space to jump, mouse to look, Tab to free the cursor,
  E or click to use the laptop / closet / notebook / door (keys 1-4 are shortcuts).
- Microbus stop: 1-4 make a hand sign, Y / N answer the driver.
- Microbus ride: F fast-forward, V switch camera (chase / front seat), Enter skips the ride.

## The city: OpenStreetMap -> game (module `:mapgen`)

The ride uses a city generated from OpenStreetMap data. The repo ships a SYNTHETIC sample area
(tools/osm/sample_synthetic.osm) so everything runs out of the box. To use real Alexandria streets:

1. Go to https://overpass-turbo.eu, zoom to the area (e.g. Sidi Gaber -> Abu Qir; export long
   corridors in a few overlapping pieces), and run:

       [out:xml][timeout:180];
       (
         way["highway"]({{bbox}});
         way["building"]({{bbox}});
         node["name"]({{bbox}});
       );
       (._;>;);
       out body;

2. Export -> "raw OSM data", save as tools/osm/<something>.osm
3. Edit mapgen/config/alex.properties: set `osm=`, keep `origin=` fixed once chosen, and set the two
   places the ride uses (`place.home`, `place.campus`) either as `lat,lon` or `name:<part of an OSM name>`.
4. Run `./gradlew :mapgen:run`

It writes game/src/main/resources/Scenes/alex/ (city.json, roads.json, tile_X_Z.j3o) and
Textures/City/. The game streams tiles around the bus, routes with A* over roads.json (one-way streets
respected, driving on the right), and adds simple traffic. If the city files are missing, the ride is
skipped.

Map data (c) OpenStreetMap contributors, ODbL: keep the credit (it is shown during the ride).

## Start screen art

Interface/Title/ is drawn by tools/title/make_title_assets.py with the Bangers font (OFL):

    python3 tools/title/make_title_assets.py <Bangers .ttf/.woff> <logo.png>

The start screen draws only the logo and the START / QUIT buttons. Everything behind them is the real
3D bedroom: the player asleep on the bed in a messy room, with the camera drifting slowly. The other
pictures in that folder (bursts, papers, halftone, press_enter) are no longer used.

The sleeping player is Models/player_placeholder.glb, a stand-in until the real player model exists
(see world/Sleeper.kt: PLAYER_MODEL). It is a third-party character model, so replace it before any
public release.

Framing the shot: run with -Dtitle.noUi=true -Dtitle.eye=x,y,z -Dtitle.target=x,y,z.

---

# cssurvival (template notes)

This is the readme for cssurvival, try to keep it up to date with any information future-you will wish past-you
remembered to write down

## Project set up
This is a gradle project using JMonkey Engine and other java libraries

# Modules : 

Game module `:game` : holds `build.gradle` dependencies for the game code & should hold your code.

Desktop module `:desktop` : holds `build.gradle` for desktop dependencies & uses the `:game` module, this module can hold the desktop gui.

Android module `:app` : holds `build.gradle` for the android dependencies & uses the `:game` module, this module can hold android dependent gui.


# Running Game : 

### Desktop : 

```gradle
./gradlew run
```


### Android : 

Install the app on a connected device via adb.

```bash
    $./gradlew :app:installDebug
```
If you are using Android Studio launch and debug options will be available directly within the IDE



# Building Game :

### Desktop :

```bash
    $./gradlew :desktop:copyJars
```


### Android : 
```gradle
    $./gradlew :app:assemble
```

Note that if you are releasing your app on the android play store it must be signed with an appropriate key, see
https://developer.android.com/studio/build/building-cmdline for more details on how to produce such apks



### Distribute with a JRE

Distributing with a JRE means you'll need to provide an operating specific bundle for each OS you are
targeting (which is a disadvantage) but your end use will not have to have a JRE locally installed
(which is an advantage).

Either:

In your IDE execute the gradle task distZip (which you'll find under gradle > distributions > buildAllDistributions)

Or:

In the command line open at the root of this project enter the following command: gradlew buildAllDistributions

Then you will find a series of zip in the build/distributions folder. These zip(s) will contain your game, all the libraries to run it and an
OS specific JRE. (The same files will also be available unzipped in a folder, which may be useful if distributing via steampipe or similar).


References :



=> gradlew for android:
https://developer.android.com/studio/build/building-cmdline

=> Gradle DSL : https://docs.gradle.org/current/dsl/index.html

=> Gradle for java : https://docs.gradle.org/current/userguide/multi_project_builds.html

=> Gradle/Groovy Udacity course by google : https://github.com/udacity/ud867/blob/master/1.11-Exercise-ConfigureFileSystemTasks/solution.gradle


=> See JMonkeyEngine Android Examples : https://github.com/Scrappers-glitch/jme3-Simple-Examples

https://github.com/Scrappers-glitch/DBTraining

https://github.com/Scrappers-glitch/Superior-Extended-Engine/tree/master/demoApp


=> See JMonkeyEngine Desktop Example : https://github.com/Scrappers-glitch/basic-gradle-template

=> See JMonkeyEngine RPI armhf Desktop Example : https://github.com/Scrappers-glitch/JmeCarPhysicsTestRPI



