-- Table creation script for RFID POC (SQLite)
CREATE TABLE IF NOT EXISTS scans (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  epc TEXT NOT NULL,
  timestamp TEXT NOT NULL,
  deviceId TEXT NOT NULL,
  type TEXT NOT NULL,
  createdAt TEXT NOT NULL DEFAULT (datetime('now'))
);

-- Optional index for faster queries by EPC or timestamp
CREATE INDEX IF NOT EXISTS idx_scans_epc ON scans(epc);
CREATE INDEX IF NOT EXISTS idx_scans_createdAt ON scans(createdAt);
