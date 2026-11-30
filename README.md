# GeoScatto

**App Android per la fotografia geotaggata con mappe vettoriali OpenStreetMap Shortbread, gestione completa dei metadati EXIF, banner posizione personalizzabili, widget schermata home e backup automatico su Google Drive.**

**Android app for geotagged photography featuring OpenStreetMap Shortbread vector maps, full EXIF metadata editing, customizable location banners, a home screen widget, and automatic Google Drive backup.**

[🇮🇹 Italiano](#italiano) · [🇬🇧 English](#english)

---

<a name="italiano"></a>
## 🇮🇹 Italiano

### Panoramica
**GeoScatto** è un'applicazione Android nativa sviluppata in **Kotlin**, **Jetpack Compose** e **Material Design 3** per scattare, importare e organizzare fotografie con coordinate GPS e dati geografici integrati direttamente nei metadati EXIF del file. Tutte le foto restano salvate esclusivamente sul dispositivo nella cartella scelta dall'utente (senza database locali o remoti proprietari), con possibilità di backup automatico sul proprio spazio Google Drive.

### Funzionalità principali
- **Mappa interattiva OpenStreetMap Shortbread (MapLibre)**
  - Selezione dello stile cartografico (**Colorful**, **Neutrino**, **Graybeard**).
  - Visualizzazione in tempo reale del **GPS reale** e possibilità di impostare una **posizione personalizzata** tramite ricerca indirizzo/coordinate (Nominatim) o tocco prolungato sulla mappa.
- **Fotocamera e importazione da galleria**
  - Acquisizione foto con **CameraX** (cambio fotocamera, controllo flash) e importazione sicura tramite **Android Photo Picker** (zero permessi broad di archiviazione).
  - Salvataggio diretto sul dispositivo nella cartella predefinita `Pictures/GeoScatto`, in una sottocartella personalizzata in `Pictures/` oppure in una cartella scelta tramite **Storage Access Framework (SAF)**.
  - Tutti i file salvati o importati mantengono il suffisso `_GS_.jpg`.
- **Banner posizione configurabile sulle foto**
  - Attivabile/disattivabile dalle impostazioni (`⋮` accanto alla barra di ricerca o icona Impostazioni nella Cronologia) con 3 stili:
    1. **Banner completo (default):** miniatura mappa OSM, indirizzo, coordinate e data.
    2. **Banner semplice:** indirizzo, coordinate e data.
    3. **Banner minimale:** coordinate e data.
- **Cronologia Scatti e Editor EXIF**
  - Visualizzazione delle foto direttamente dalla cartella selezionata sul dispositivo, con ricerca per luogo, note, nome file o coordinate e filtro (`Tutte` / `Con GPS`).
  - Scheda dettaglio con anteprima integrale della foto e sezioni espandibili per **Modifica Data e Coordinate EXIF** (incluso ripristino rapido alla posizione attiva sulla mappa) e **Metadati EXIF Integrati nel File**.
  - Condivisione ed eliminazione diretta del file dal dispositivo.
- **Widget per la schermata Home**
  - Mostra in tempo reale le coordinate GPS attuali (o la posizione impostata), l'orario di aggiornamento, il pulsante di refresh rapido e il tasto **Scatta con Geotag** per aprire direttamente la fotocamera.
- **Backup automatico su Google Drive**
  - Sincronizzazione automatica e manuale nella cartella `GeoScatto Backup` sul proprio Google Drive tramite **Google OAuth** con ambito minimo `drive.file` (accesso limitato ai soli file creati dall'app, senza salvataggio persistente dei token).
  - Pianificazione in background tramite **WorkManager** con scelta rete (**Solo Wi-Fi** o qualsiasi rete) e frequenza (**Automatico: subito + ogni giorno**, **Ogni 6 ore**, **Giornaliero**).

### Stack tecnologico
- **Linguaggio & UI:** Kotlin, Jetpack Compose, Material Design 3, Navigation Compose (type-safe routes), Adaptive Layout (`NavigationBar` / `NavigationRail`).
- **Mappe & Posizione:** MapLibre Android SDK, Google Play Services Location (`FusedLocationProviderClient`), Nominatim Geocoding (Retrofit + Moshi + OkHttp).
- **Fotocamera & Immagini:** AndroidX CameraX, Photo Picker (`PickVisualMedia`), AndroidX ExifInterface, Coil Compose.
- **Dati, Preferenze & Background:** Jetpack DataStore Preferences, Storage Access Framework (`OpenDocumentTree`), MediaStore API, AndroidX WorkManager.
- **Backup Cloud:** Google Play Services Identity (`AuthorizationClient` OAuth 2.0) + Google Drive REST API v3.
- **Test:** JUnit 4, Kotlinx Coroutines Test, Robolectric.

### Permessi Android richiesti
- `INTERNET` / `ACCESS_NETWORK_STATE` — caricamento mappe, geocoding, miniatura mappa del banner e backup su Google Drive.
- `ACCESS_FINE_LOCATION` / `ACCESS_COARSE_LOCATION` — rilevamento della posizione GPS reale e aggiornamento del widget.
- `CAMERA` — acquisizione foto dall'interno dell'app.
- *(Nessun permesso invasivo per la galleria: l'importazione usa Android Photo Picker e la selezione cartelle usa SAF).*

### Struttura del progetto
```text
app/src/main/java/com/example/
├── GeoScattoApp.kt                  # Application & dependency container
├── MainActivity.kt                  # Navigation Compose & adaptive scaffold
├── data/
│   ├── banner/PhotoBannerRenderer.kt
│   ├── drive/                       # GoogleDriveBackupManager & DriveBackupWorker
│   ├── exif/ExifMetadataHelper.kt
│   ├── local/LocationPreferencesRepository.kt
│   ├── location/DeviceLocationTracker.kt
│   ├── model/GeoModels.kt
│   ├── network/GeocodingRepository.kt
│   └── repository/PhotoRepository.kt
├── ui/
│   ├── GeoScattoViewModel.kt
│   ├── components/GeoComponents.kt  # Controlli mappa, impostazioni, utility
│   ├── screens/                     # MapScreen, CameraScreen, GalleryScreen, PhotoDetailScreen
│   └── theme/                       # Color, Theme, Typography
└── widget/GeoScattoWidgetProvider.kt
```

### Build e Test
- **Requisiti:** JDK 11+, Android SDK (`compileSdk 36`, `minSdk 24`, `targetSdk 36`).
- **Compilazione debug:**
  ```bash
  gradle :app:assembleDebug
  ```
- **Esecuzione test unitari e Robolectric:**
  ```bash
  gradle :app:testDebugUnitTest
  ```
- **Nota per il backup Google Drive su build proprie:** configurare il proprio progetto Google Cloud con Drive API abilitata e registrare il package name dell'app (`applicationId`) e lo SHA-1 del certificato di firma nella console OAuth.

---

<a name="english"></a>
## 🇬🇧 English

### Overview
**GeoScatto** is a native Android application built with **Kotlin**, **Jetpack Compose**, and **Material Design 3** for capturing, importing, and managing geotagged photos with GPS coordinates and location details embedded directly in EXIF metadata. All photos are stored strictly on the user's device in their chosen folder (with no proprietary local or remote photo database), with optional automatic backup to Google Drive.

### Key Features
- **Interactive OpenStreetMap Shortbread Map (MapLibre)**
  - Switchable vector map styles (**Colorful**, **Neutrino**, **Graybeard**).
  - Real-time **device GPS** tracking and support for setting a **custom location** via address/coordinate search (Nominatim) or long-press on the map.
- **Camera & Gallery Import**
  - Built-in **CameraX** capture (lens switch, flash modes) and privacy-friendly import via **Android Photo Picker** (no broad storage permissions required).
  - Direct on-device storage in `Pictures/GeoScatto`, any custom folder inside `Pictures/`, or any user-selected directory via **Storage Access Framework (SAF)**.
  - All saved and imported photos use the `_GS_.jpg` filename suffix.
- **Customizable Photo Location Banner**
  - Configurable from Settings (`⋮` next to the map search bar or the Settings button in History) with 3 styles:
    1. **Complete banner (default):** OSM mini-map thumbnail, address, coordinates, and date/time.
    2. **Simple banner:** address, coordinates, and date/time.
    3. **Minimal banner:** coordinates and date/time.
- **Photo History & EXIF Editor**
  - Reads photos directly from the active device folder, with instant search (place, notes, filename, coordinates) and filters (`All` / `With GPS`).
  - Photo detail view shows the full uncropped image alongside collapsible panels for **Edit EXIF Date & Coordinates** (including one-tap sync with the active map pin) and **Embedded EXIF Metadata Inspector**.
  - Direct file sharing and on-device deletion.
- **Home Screen Widget**
  - Displays live coordinates and active mode badge, last update timestamp, a manual refresh action, and a quick **Scatta con Geotag** button that launches straight into the camera.
- **Automatic Google Drive Backup**
  - Automatic and manual sync to a `GeoScatto Backup` folder on the user's Google Drive via **Google OAuth** using the least-privilege `drive.file` scope (access restricted solely to app-created files, with no persistent access-token storage).
  - Background scheduling via **WorkManager** with network constraint toggle (**Wi-Fi only** or any network) and frequency options (**Immediate + Daily**, **Every 6 hours**, **Daily**).

### Tech Stack
- **Language & UI:** Kotlin, Jetpack Compose, Material Design 3, Navigation Compose (type-safe routes), adaptive `NavigationBar` / `NavigationRail`.
- **Maps & Location:** MapLibre Android SDK, Google Play Services Location (`FusedLocationProviderClient`), Nominatim Geocoding (Retrofit + Moshi + OkHttp).
- **Camera & Media:** AndroidX CameraX, Photo Picker (`PickVisualMedia`), AndroidX ExifInterface, Coil Compose.
- **Storage, Preferences & Background Work:** Jetpack DataStore Preferences, Storage Access Framework (`OpenDocumentTree`), MediaStore API, AndroidX WorkManager.
- **Cloud Backup:** Google Play Services Identity (`AuthorizationClient` OAuth 2.0) + Google Drive REST API v3.
- **Testing:** JUnit 4, Kotlinx Coroutines Test, Robolectric.

### Android Permissions
- `INTERNET` / `ACCESS_NETWORK_STATE` — map tiles, geocoding, banner mini-map rendering, and Google Drive backup.
- `ACCESS_FINE_LOCATION` / `ACCESS_COARSE_LOCATION` — real-time GPS coordinates and home widget updates.
- `CAMERA` — taking photos inside the app.
- *(No broad gallery/storage permissions: photo imports use Android Photo Picker and custom directories use SAF).*

### Project Structure
```text
app/src/main/java/com/example/
├── GeoScattoApp.kt                  # Application & dependency container
├── MainActivity.kt                  # Navigation Compose & adaptive scaffold
├── data/
│   ├── banner/PhotoBannerRenderer.kt
│   ├── drive/                       # GoogleDriveBackupManager & DriveBackupWorker
│   ├── exif/ExifMetadataHelper.kt
│   ├── local/LocationPreferencesRepository.kt
│   ├── location/DeviceLocationTracker.kt
│   ├── model/GeoModels.kt
│   ├── network/GeocodingRepository.kt
│   └── repository/PhotoRepository.kt
├── ui/
│   ├── GeoScattoViewModel.kt
│   ├── components/GeoComponents.kt  # Map controls, settings dialog, helpers
│   ├── screens/                     # MapScreen, CameraScreen, GalleryScreen, PhotoDetailScreen
│   └── theme/                       # Color, Theme, Typography
└── widget/GeoScattoWidgetProvider.kt
```

### Build & Test
- **Requirements:** JDK 11+, Android SDK (`compileSdk 36`, `minSdk 24`, `targetSdk 36`).
- **Build debug APK:**
  ```bash
  gradle :app:assembleDebug
  ```
- **Run unit & Robolectric tests:**
  ```bash
  gradle :app:testDebugUnitTest
  ```
- **Note for Google Drive backup on custom builds:** enable the Google Drive API in your Google Cloud project and configure an Android OAuth client matching your `applicationId` and signing certificate SHA-1.
