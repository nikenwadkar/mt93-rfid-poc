-- Table creation script for RFID POC (PostgreSQL / Vercel Postgres)
CREATE TABLE IF NOT EXISTS scans (
  id SERIAL PRIMARY KEY,
  epc TEXT NOT NULL,
  timestamp TEXT NOT NULL,
  "deviceId" TEXT NOT NULL,
  type TEXT NOT NULL,
  "createdAt" TEXT NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_scans_epc ON scans(epc);
CREATE INDEX IF NOT EXISTS idx_scans_createdAt ON scans("createdAt");
