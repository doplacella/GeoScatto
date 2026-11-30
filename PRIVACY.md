# Informativa sulla Privacy / Privacy Policy — GeoScatto

**Ultimo aggiornamento / Last updated:** 2026-11-30

[🇮🇹 Italiano](#italiano) · [🇬🇧 English](#english)

---

<a name="italiano"></a>
## 🇮🇹 Italiano

### 1. Principi generali
**GeoScatto** è progettata con un approccio *privacy-first*: le fotografie scattate o importate e i relativi metadati EXIF vengono archiviati **esclusivamente sul dispositivo dell'utente** nella cartella selezionata. L'applicazione **non** utilizza server proprietari dello sviluppatore, **non** integra SDK pubblicitari e **non** raccoglie dati per finalità di profilazione o tracciamento.

### 2. Dati trattati e finalità

#### a) Posizione geografica (`ACCESS_FINE_LOCATION`, `ACCESS_COARSE_LOCATION`)
- **Cosa viene utilizzato:** coordinate GPS del dispositivo (latitudine e longitudine).
- **Finalità:** mostrare la posizione corrente sulla mappa, aggiornare le coordinate nel widget della schermata Home e associare le coordinate GPS (metadati EXIF ed eventuale banner grafico) alle foto scattate o importate, salvo che l'utente scelga una posizione personalizzata sulla mappa.
- **Conservazione:** le ultime coordinate rilevate e le preferenze dell'app vengono salvate localmente sul dispositivo tramite Android DataStore Preferences. Non vengono inviate a server dello sviluppatore.

#### b) Fotocamera e File multimediali (`CAMERA`, Photo Picker, SAF)
- **Fotocamera:** utilizzata esclusivamente quando l'utente avvia uno scatto dall'app.
- **Galleria e Cartelle:** GeoScatto utilizza **Android Photo Picker** per importare singole immagini scelte dall'utente e **Storage Access Framework (SAF)** / **MediaStore** per salvare e leggere le foto nella cartella selezionata dall'utente (`Pictures/GeoScatto` o altra cartella scelta), senza richiedere permessi broad di lettura sull'intera memoria del dispositivo.

#### c) Servizi cartografici e geocoding di terze parti
Per offrire mappe vettoriali e ricerca/conversione di indirizzi, l'app effettua richieste HTTPS verso:
- **VersaTiles (`tiles.versatiles.org`)** — stili e tasselli vettoriali OpenStreetMap Shortbread per la mappa interattiva.
- **OpenStreetMap Tile Server (`tile.openstreetmap.org`)** — miniatura mappa nel banner fotografico quando è attivo lo stile *Banner completo*.
- **OpenStreetMap Nominatim (`nominatim.openstreetmap.org`)** — ricerca indirizzi e geocoding inverso delle coordinate.

Questi servizi ricevono le coordinate o i termini di ricerca inviati e l'indirizzo IP della connessione secondo le rispettive informative sulla privacy.

#### d) Backup automatico su Google Drive (opzionale)
- **Disattivato per impostazione predefinita:** il backup su Google Drive viene attivato solo su esplicita richiesta e autorizzazione dell'utente nelle Impostazioni.
- **Ambito minimo (`drive.file`):** GeoScatto richiede esclusivamente il permesso Google OAuth `https://www.googleapis.com/auth/drive.file`, che consente all'app di accedere **solo** alla cartella `GeoScatto Backup` e ai file creati o caricati dall'app stessa, senza poter leggere o modificare gli altri file presenti sul Google Drive dell'utente.
- **Gestione token:** l'autorizzazione è gestita tramite Google Play Services Identity; i token di accesso temporanei restano esclusivamente in memoria durante la sincronizzazione e non vengono salvati in chiaro né registrati nei log.
- **Esecuzione in background:** se abilitato, il backup usa Android WorkManager rispettando la preferenza dell'utente (solo Wi-Fi o qualsiasi rete) e la frequenza scelta.

### 3. Condivisione e trasferimento dei dati
GeoScatto non vende, non cede e non condivide dati personali con terze parti commerciali. Le foto e i metadati escono dal dispositivo solo quando:
1. L'utente usa esplicitamente la funzione **Condividi** su una foto.
2. L'utente abilita volontariamente il **Backup su Google Drive** verso il proprio account Google personale.

### 4. Conservazione, revoca ed eliminazione dei dati
- **Sul dispositivo:** è possibile eliminare singole foto dall'app o dal gestore file del dispositivo; disinstallando l'app vengono rimosse anche le preferenze locali salvate in DataStore.
- **Su Google Drive:** è possibile disattivare il backup automatico dalle Impostazioni di GeoScatto, eliminare la cartella `GeoScatto Backup` dal proprio Google Drive e revocare in qualsiasi momento l'accesso dell'app dalle impostazioni di sicurezza del proprio Account Google.

### 5. Privacy dei minori
L'applicazione non è rivolta a minori di 13 anni e non raccoglie consapevolmente dati personali riferiti a minori.

### 6. Modifiche alla presente informativa
Eventuali aggiornamenti a questa informativa verranno pubblicati in questo file nel repository del progetto con indicazione della data di revisione.

### 7. Contatti
Per domande o richieste relative alla privacy, contattare il responsabile del progetto all'indirizzo email indicato nella pagina del repository o nello store, oppure aprire una segnalazione tramite GitHub Issues.

---

<a name="english"></a>
## 🇬🇧 English

### 1. Overview
**GeoScatto** is built with a privacy-first design: photos you capture or import and their EXIF metadata are stored **exclusively on your device** in the folder you choose. The app does **not** run developer-owned backend servers, does **not** include advertising SDKs, and does **not** collect analytics or tracking profiles.

### 2. Data Processed and Purposes

#### a) Location Data (`ACCESS_FINE_LOCATION`, `ACCESS_COARSE_LOCATION`)
- **What is used:** device GPS coordinates (latitude and longitude).
- **Purpose:** displaying your live location on the map, updating the Home Screen Widget coordinates, and embedding GPS coordinates (in EXIF metadata and optional photo banners) when capturing or importing photos, unless you manually choose a custom map pin.
- **Storage:** the last known real coordinates and app preferences are stored locally on your device via Android DataStore Preferences and are never sent to developer servers.

#### b) Camera and Media Files (`CAMERA`, Photo Picker, SAF)
- **Camera:** accessed only when you actively take a photo inside the app.
- **Gallery & Folders:** GeoScatto uses the **Android Photo Picker** to import photos you explicitly select and **Storage Access Framework (SAF)** / **MediaStore** to save and read photos in your chosen folder (`Pictures/GeoScatto` or your custom directory), without requesting broad storage permissions.

#### c) Third-Party Map and Geocoding Services
To render maps and resolve addresses, the app sends standard HTTPS requests to:
- **VersaTiles (`tiles.versatiles.org`)** — OpenStreetMap Shortbread vector map styles and tiles.
- **OpenStreetMap Tile Server (`tile.openstreetmap.org`)** — mini-map thumbnail rendering when the *Complete banner* style is enabled.
- **OpenStreetMap Nominatim (`nominatim.openstreetmap.org`)** — address search and reverse geocoding.

These providers receive the requested tile coordinates or search/coordinate query along with your IP address in accordance with their respective privacy policies.

#### d) Optional Automatic Google Drive Backup
- **Off by default:** Google Drive backup only runs if you explicitly turn it on and grant consent in Settings.
- **Least-privilege scope (`drive.file`):** GeoScatto requests only the `https://www.googleapis.com/auth/drive.file` OAuth scope, limiting access strictly to the `GeoScatto Backup` folder and photos created or uploaded by GeoScatto—never other files in your Google Drive.
- **Token handling:** OAuth authorization is handled through Google Play Services Identity; short-lived access tokens remain strictly in memory during sync and are never stored persistently or logged.
- **Background scheduling:** when enabled, Android WorkManager runs backups according to your selected network constraint (Wi-Fi only or any network) and schedule.

### 3. Data Sharing
GeoScatto does not sell, rent, or share personal data with advertisers or data brokers. Photos and metadata leave your device only when:
1. You explicitly tap **Share** on a photo.
2. You enable **Google Drive Backup** to upload your GeoScatto folder to your own Google Drive account.

### 4. Data Retention, Deletion, and Revocation
- **On-device:** you can delete any photo inside the app or using your device's file manager; uninstalling the app removes all local DataStore preferences.
- **On Google Drive:** you can disable automatic backup in GeoScatto Settings at any time, delete the `GeoScatto Backup` folder from your Google Drive, and revoke app access from your Google Account permissions settings.

### 5. Children's Privacy
GeoScatto is not directed to children under 13 and does not knowingly collect personal data from children.

### 6. Changes to This Policy
Updates to this Privacy Policy will be published in this file in the project repository with an updated revision date.

### 7. Contact
For privacy questions or requests, please contact the developer via the email address listed on the repository/store page or open an issue via GitHub Issues.
