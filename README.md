# Newland MT93 UHF RFID POC

A minimal, demo-ready Proof of Concept for capturing UHF RFID EPC tags on a **Newland MT93 (Android 13)** handheld, storing them locally in **Room (SQLite)**, and syncing them to a **Node.js + Express + SQLite (Turso/libSQL)** backend hosted on **Vercel** with a custom domain.

---

## Project Structure

```text
RFID Project/
├── backend/
│   ├── api/
│   │   └── index.js        # Vercel serverless entry point
│   ├── vercel.json         # Routes all traffic to /api/index.js
│   ├── package.json        # Express, @libsql/client, cors
│   ├── schema.sql          # SQLite table creation script
│   ├── db.js               # Turso (Vercel) or local SQLite file connection
│   └── server.js           # REST API: POST /api/scans, GET /api/scans, GET /health
└── android/
    ├── build.gradle.kts
    ├── settings.gradle.kts
    └── app/
        ├── build.gradle.kts
        └── src/main/
            ├── AndroidManifest.xml
            ├── java/com/example/mt93rfidpoc/
            │   ├── MainActivity.kt
            │   ├── data/
            │   │   ├── ScanEntity.kt
            │   │   ├── ScanDao.kt
            │   │   └── AppDatabase.kt
            │   ├── network/
            │   │   └── ScanApiClient.kt
            │   ├── rfid/
            │   │   └── RfidScannerManager.kt   # Intent receiver + Newland SDK TODO hooks
            │   └── ui/
            │       └── ScanAdapter.kt
            └── res/
                ├── layout/activity_main.xml
                ├── layout/item_scan.xml
                └── values/{strings.xml,themes.xml}
```

---

## 1. Deploy Backend to Vercel & Attach Custom Domain

> **Why Turso (hosted SQLite)?** Vercel runs serverless functions with an ephemeral filesystem, so a local `.db` file inside Vercel will not persist across requests. Using `@libsql/client` keeps the exact same SQLite `schema.sql` while persisting data in Turso's free hosted SQLite when `TURSO_DATABASE_URL` is set (and falling back to a local `rfid_scans.db` file when running locally).

### Step A: Create a Free Hosted SQLite Database (Turso)
1. Install Turso CLI (`brew install tursodatabase/tap/turso`) and log in (`turso auth login`).
2. Create a database and get its URL + auth token:
   ```bash
   turso db create mt93-rfid-poc
   turso db show mt93-rfid-poc --url
   turso db tokens create mt93-rfid-poc
   ```

### Step B: Deploy `backend/` to Vercel
```bash
cd backend
vercel
```
Add the two environment variables in **Vercel Dashboard → Project → Settings → Environment Variables** (or via CLI):
- `TURSO_DATABASE_URL` = `libsql://...`
- `TURSO_AUTH_TOKEN` = `<your-token>`

Then deploy to production:
```bash
vercel --prod
```

### Step C: Attach Your Custom Domain
1. In **Vercel Dashboard → Project → Settings → Domains**, click **Add** and enter your domain (e.g. `rfid.yourdomain.com`).
2. Add the **CNAME** (e.g. `rfid` → `cname.vercel-dns.com`) or **A** record (`76.76.21.21` for apex domain) shown by Vercel in your DNS provider.
3. Wait for Vercel to issue the automatic SSL certificate (`https://rfid.yourdomain.com`).

### Verify Your Live Vercel Endpoint
```bash
curl https://rfid.yourdomain.com/health

curl -X POST https://rfid.yourdomain.com/api/scans \
  -H "Content-Type: application/json" \
  -d '{
    "epc": "E200001234567890",
    "timestamp": "2026-11-28T11:40:00",
    "deviceId": "MT93-001",
    "type": "Box"
  }'

curl https://rfid.yourdomain.com/api/scans
```

---

## 2. Run Backend Locally (Optional for Dev)
```bash
cd backend
npm install
npm start
```
Without `TURSO_DATABASE_URL`, it automatically uses a local `backend/rfid_scans.db` SQLite file on `http://0.0.0.0:3000`.

---

## 3. Fix Your Domain in the Android App

1. Open `android/app/src/main/java/com/example/mt93rfidpoc/MainActivity.kt`.
2. Update `DEFAULT_SERVER_URL` to your custom Vercel HTTPS domain:
   ```kotlin
   private const val DEFAULT_SERVER_URL = "https://rfid.yourdomain.com"
   ```
   *(You can also edit it at runtime in the **Server URL** input at the top of the app.)*

---

## 4. Install and Test on the Newland MT93

1. Open `android/` in **Android Studio**, let Gradle sync, and run on the MT93 over USB (with **USB Debugging** enabled).
2. Configure the MT93 **Scan Settings / UHF Wedge** to **Broadcast / Intent** mode:
   - Broadcast Action: `nlscan.action.SCANNER_RESULT` (or `com.nlscan.uhf.ACTION_TAG_SCANNED`)
   - Extra key: `SCAN_BARCODE1` (or `epc` / `uhf_epc` / `data`)
   - Or integrate the Newland UHF `.aar`/`.jar` SDK via the `TODO` comments in `RfidScannerManager.kt`.
3. Scan tags (or tap **SIMULATE TAG**) → tags appear immediately as **PENDING** in Room → tap **SYNC TO SERVER** → rows turn **SYNCED** and are stored in your Vercel-connected database.
