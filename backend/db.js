const fs = require('fs');
const path = require('path');
const { createClient } = require('@libsql/client');
const { Pool } = require('pg');

const SQLITE_SCHEMA_PATH = path.join(__dirname, 'schema.sql');
const POSTGRES_SCHEMA_PATH = path.join(__dirname, 'schema.postgres.sql');

const pgConnectionString = process.env.POSTGRES_URL || process.env.DATABASE_URL;
const isPostgres = Boolean(pgConnectionString);

let sqliteClient;
let pgPool;
let initPromise;

function getSqliteClient() {
  if (!sqliteClient) {
    const localPath = process.env.DB_PATH || path.join(__dirname, 'rfid_scans.db');
    sqliteClient = createClient({ url: `file:${localPath}` });
  }
  return sqliteClient;
}

function getPgPool() {
  if (!pgPool) {
    pgPool = new Pool({
      connectionString: pgConnectionString,
      ssl: { rejectUnauthorized: false },
    });
  }
  return pgPool;
}

async function initDb() {
  if (!initPromise) {
    initPromise = (async () => {
      if (isPostgres) {
        const pool = getPgPool();
        const schema = fs.readFileSync(POSTGRES_SCHEMA_PATH, 'utf8');
        await pool.query(schema);
      } else {
        const db = getSqliteClient();
        const schema = fs.readFileSync(SQLITE_SCHEMA_PATH, 'utf8');
        const statements = schema
          .split(';')
          .map((s) => s.trim())
          .filter(Boolean);
        for (const sql of statements) {
          await db.execute(sql);
        }
      }
    })();
  }
  return initPromise;
}

async function insertScan({ epc, timestamp, deviceId, type, createdAt }) {
  await initDb();
  if (isPostgres) {
    const pool = getPgPool();
    const res = await pool.query(
      `INSERT INTO scans (epc, timestamp, "deviceId", type, "createdAt")
       VALUES ($1, $2, $3, $4, $5)
       RETURNING id, epc, timestamp, "deviceId", type, "createdAt"`,
      [epc, timestamp, deviceId, type, createdAt]
    );
    return res.rows[0];
  }

  const db = getSqliteClient();
  const result = await db.execute({
    sql: `INSERT INTO scans (epc, timestamp, deviceId, type, createdAt)
          VALUES (?, ?, ?, ?, ?)`,
    args: [epc, timestamp, deviceId, type, createdAt],
  });
  return {
    id: Number(result.lastInsertRowid),
    epc,
    timestamp,
    deviceId,
    type,
    createdAt,
  };
}

async function getAllScans() {
  await initDb();
  if (isPostgres) {
    const pool = getPgPool();
    const res = await pool.query(
      `SELECT id, epc, timestamp, "deviceId", type, "createdAt"
       FROM scans
       ORDER BY id DESC`
    );
    return res.rows;
  }

  const db = getSqliteClient();
  const result = await db.execute(
    `SELECT id, epc, timestamp, deviceId, type, createdAt
     FROM scans
     ORDER BY id DESC`
  );
  return result.rows;
}

async function clearAllScans() {
  await initDb();
  if (isPostgres) {
    const pool = getPgPool();
    await pool.query('TRUNCATE TABLE scans RESTART IDENTITY');
    return;
  }

  const db = getSqliteClient();
  await db.execute('DELETE FROM scans');
}

module.exports = {
  initDb,
  insertScan,
  getAllScans,
  clearAllScans,
  isPostgres,
};
