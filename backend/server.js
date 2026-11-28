const express = require('express');
const path = require('path');
const cors = require('cors');
const { insertScan, getAllScans, clearAllScans, isPostgres } = require('./db');

const app = express();
const PORT = process.env.PORT || 3000;
const HOST = process.env.HOST || '0.0.0.0';

app.use(cors());
app.use(express.json({ limit: '1mb' }));

function validateScanPayload(body) {
  if (!body || typeof body !== 'object' || Array.isArray(body)) {
    return 'Request body must be a JSON object.';
  }

  const requiredFields = ['epc', 'timestamp', 'deviceId', 'type'];
  for (const field of requiredFields) {
    if (typeof body[field] !== 'string' || body[field].trim().length === 0) {
      return `Field "${field}" is required and must be a non-empty string.`;
    }
  }

  const parsedDate = Date.parse(body.timestamp);
  if (Number.isNaN(parsedDate)) {
    return 'Field "timestamp" must be a valid ISO-8601 date/time string (e.g. 2026-11-28T11:40:00).';
  }

  return null;
}

// Serve live web dashboard
app.get('/', (_req, res) => {
  res.sendFile(path.join(__dirname, 'public', 'index.html'));
});

// Health check endpoint
app.get('/health', (_req, res) => {
  res.json({
    status: 'ok',
    storage: isPostgres ? 'postgres' : 'sqlite',
    time: new Date().toISOString(),
  });
});

// POST /api/scans - Receive a single RFID scan from MT93
app.post('/api/scans', async (req, res) => {
  const validationError = validateScanPayload(req.body);
  if (validationError) {
    return res.status(400).json({
      success: false,
      error: validationError,
    });
  }

  const epc = req.body.epc.trim();
  const timestamp = req.body.timestamp.trim();
  const deviceId = req.body.deviceId.trim();
  const type = req.body.type.trim();
  const createdAt = new Date().toISOString();

  try {
    const saved = await insertScan({ epc, timestamp, deviceId, type, createdAt });
    return res.status(201).json({
      success: true,
      data: saved,
    });
  } catch (err) {
    console.error('Database insert error:', err);
    return res.status(500).json({
      success: false,
      error: 'Failed to store scan in database.',
    });
  }
});

// GET /api/scans - View all stored scans (useful for live demo)
app.get('/api/scans', async (_req, res) => {
  try {
    const rows = await getAllScans();
    return res.json({
      success: true,
      count: rows.length,
      data: rows,
    });
  } catch (err) {
    console.error('Database query error:', err);
    return res.status(500).json({
      success: false,
      error: 'Failed to fetch scans from database.',
    });
  }
});

// DELETE /api/scans - Clear all stored scans
app.delete('/api/scans', async (_req, res) => {
  try {
    await clearAllScans();
    return res.json({
      success: true,
      message: 'All scans cleared.',
    });
  } catch (err) {
    console.error('Database clear error:', err);
    return res.status(500).json({
      success: false,
      error: 'Failed to clear scans from database.',
    });
  }
});

// Malformed JSON handler
app.use((err, _req, res, next) => {
  if (err && err.type === 'entity.parse.failed') {
    return res.status(400).json({
      success: false,
      error: 'Invalid JSON payload.',
    });
  }
  return next(err);
});

// 404 fallback
app.use((_req, res) => {
  res.status(404).json({
    success: false,
    error: 'Endpoint not found.',
  });
});

if (require.main === module) {
  app.listen(PORT, HOST, () => {
    console.log(`RFID POC backend listening on http://${HOST}:${PORT}`);
    console.log(`POST /api/scans | GET /api/scans | GET /health`);
  });
}

module.exports = app;
