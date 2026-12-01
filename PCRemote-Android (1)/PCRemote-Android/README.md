# PC Remote - Android-App

Eine kleine App, die deine PC-Remote-Oberflaeche als eigene App oeffnet, mit Icon,
Dateien hoch-/herunterladen und einer Notfall-Seite mit **PC einschalten** (Wake-on-LAN).

## APK bauen (Android Studio)
1. Android Studio installieren (kostenlos): https://developer.android.com/studio
2. `File > Open` und diesen Ordner (PCRemote-Android) waehlen. Warten, bis "Gradle Sync" fertig ist
   (beim ersten Mal werden Komponenten geladen, das dauert einige Minuten).
3. `Build > Build Bundle(s) / APK(s) > Build APK(s)`.
4. Die Datei liegt danach unter `app/build/outputs/apk/debug/app-debug.apk`.
5. Die APK aufs Handy kopieren, antippen und "Installation aus dieser Quelle erlauben" bestaetigen.

## Alternative ohne Android Studio (GitHub)
1. Kostenloses Konto auf github.com, neues privates Repository erstellen.
2. Den gesamten Inhalt dieses Ordners hochladen (inklusive des versteckten Ordners `.github`).
3. Reiter "Actions" > "Build APK" > "Run workflow". Nach wenigen Minuten steht die APK
   unter "Artifacts" (PCRemote-APK) zum Download bereit.

## Erster Start
- Server-Adresse eintragen, z. B. `100.64.0.5:8765` (Tailscale-IP des PCs + Port).
- Optional die MAC-Adresse des PCs (zeigt PC Remote unter System > "Einschalten aus der Ferne").
- Tailscale muss auf dem Handy aktiv sein.

## PC einschalten
Ist der PC aus, zeigt die App einen Bildschirm "PC NICHT ERREICHBAR" mit dem Knopf
"PC EINSCHALTEN". Das sendet ein Wake-on-LAN-Signal. Das klappt nur, wenn das Handy im
gleichen WLAN wie der PC ist (Heimnetz). Von unterwegs ueber mobile Daten geht das nicht.
