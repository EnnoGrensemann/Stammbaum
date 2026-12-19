import express from 'express';
import path from 'path';
import { fileURLToPath } from 'url';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);

const app = express();
const distDir = path.join(__dirname, 'dist');
const FIREBASE_AUTH_ORIGIN = 'https://commanding-tome-13x0l.firebaseapp.com';

// Same-origin proxy for Firebase Auth handler so iOS Safari / ITP does not partition sessionStorage
app.use(['/__/auth', '/__/firebase'], async (req, res) => {
  try {
    const targetUrl = `${FIREBASE_AUTH_ORIGIN}${req.originalUrl}`;
    const headers = new Headers();
    for (const [k, v] of Object.entries(req.headers)) {
      if (!v || k.toLowerCase() === 'host' || k.toLowerCase() === 'connection') continue;
      headers.set(k, Array.isArray(v) ? v.join(', ') : v);
    }
    const method = req.method.toUpperCase();
    const body =
      method === 'GET' || method === 'HEAD'
        ? undefined
        : await new Promise((resolve) => {
            const chunks = [];
            req.on('data', (c) => chunks.push(c));
            req.on('end', () => resolve(Buffer.concat(chunks)));
          });

    const upstream = await fetch(targetUrl, {
      method,
      headers,
      body,
      redirect: 'manual',
    });

    res.status(upstream.status);
    upstream.headers.forEach((val, key) => {
      const lower = key.toLowerCase();
      if (lower === 'content-encoding' || lower === 'transfer-encoding' || lower === 'content-length') return;
      res.setHeader(key, val);
    });
    const buf = Buffer.from(await upstream.arrayBuffer());
    res.send(buf);
  } catch (err) {
    console.error('Auth proxy error:', err);
    res.status(502).send('Auth proxy error');
  }
});

app.use(express.static(distDir));

app.get('*', (_req, res) => {
  res.sendFile(path.join(distDir, 'index.html'));
});

const port = Number(process.env.PORT) || 8080;
const host = process.env.K_SERVICE ? '0.0.0.0' : '127.0.0.1';

app.listen(port, host, () => {
  console.log(`Stammbaum Web listening at http://localhost:${port}`);
});
