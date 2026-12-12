# GVPL Nexus ERP — Desktop & Web Companion

Multi-platform Desktop (**Windows `.exe`**, **macOS `.dmg`**, **Linux `.AppImage` & `.deb`**) and **Web PWA** companion for **Ghanshyam Valves Private Limited**, synced live with the Android app's Firebase Firestore database.

## 1-Time Firebase Web Setup (30 Seconds)

1. Open [Firebase Console](https://console.firebase.google.com/project/gen-lang-client-0238064153/settings/general).
2. Under **Your apps**, click **Add app** → **Web (`</>`)** → name it `GVPL Nexus ERP Desktop`.
3. Copy the `firebaseConfig` JSON (`apiKey`, `authDomain`, `projectId`, `storageBucket`, `messagingSenderId`, `appId`).
4. In your GitHub repository → **Settings → Secrets and variables → Actions → New repository secret**:
   - Name: `FIREBASE_WEB_CONFIG_JSON`
   - Value: paste the JSON object (e.g. `{"apiKey":"...","authDomain":"gen-lang-client-0238064153.firebaseapp.com","projectId":"gen-lang-client-0238064153","storageBucket":"gen-lang-client-0238064153.firebasestorage.app","messagingSenderId":"843610939284","appId":"..."}`).
5. Push to GitHub (or run **Actions → Build GVPL Nexus ERP Desktop & Web**).

> Even if `FIREBASE_WEB_CONFIG_JSON` is not yet set, the installed desktop app will open cleanly and show a 1-step Firebase Web Config setup screen where you can paste the config once.

## Automated Downloads

Every push builds and publishes directly to your GitHub Releases (`latest` tag):
- **Windows Installer:** `GVPL-Nexus-ERP-Setup-win-x64.exe`
- **Windows Portable:** `GVPL-Nexus-ERP-Portable-win-x64.exe`
- **macOS (Apple Silicon / Intel):** `GVPL-Nexus-ERP-mac-arm64.dmg` / `GVPL-Nexus-ERP-mac-x64.dmg`
- **Linux:** `GVPL-Nexus-ERP-linux-x64.AppImage` & `GVPL-Nexus-ERP-linux-x64.deb`
- **Web PWA Bundle:** `GVPL-Nexus-ERP-Web.zip`
