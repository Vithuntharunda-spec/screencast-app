const http = require('http');
const fs   = require('fs');
const path = require('path');
const WebSocket = require('ws');

const PORT = process.env.PORT || 8080;

// ── HTTP — serve the viewer page ──────────────────────────────────────────────
const server = http.createServer((req, res) => {
    const file = path.join(__dirname, 'public', 'viewer.html');
    fs.readFile(file, (err, data) => {
        if (err) { res.writeHead(500); res.end('viewer.html missing'); return; }
        res.writeHead(200, { 'Content-Type': 'text/html' });
        res.end(data);
    });
});

// ── WebSocket — relay between phone and laptop ─────────────────────────────────
const wss = new WebSocket.Server({ server });

let phoneSocket = null;
const viewers   = new Set();

wss.on('connection', (ws) => {
    // First message must be a JSON identify packet: { "role": "phone"|"viewer" }
    ws.once('message', (raw) => {
        let role;
        try { role = JSON.parse(raw.toString()).role; } catch { ws.close(); return; }

        if (role === 'phone') {
            phoneSocket = ws;
            console.log('[+] Phone connected');

            // Broadcast to all viewers: phone is live
            broadcast(JSON.stringify({ type: 'status', phone: true }));

            ws.on('message', (data, isBinary) => {
                // Binary = JPEG screen frame → forward to all viewers
                // Text   = JSON file response → forward to all viewers
                for (const v of viewers) {
                    if (v.readyState === WebSocket.OPEN) v.send(data, { binary: isBinary });
                }
            });

            ws.on('close', () => {
                console.log('[-] Phone disconnected');
                phoneSocket = null;
                broadcast(JSON.stringify({ type: 'status', phone: false }));
            });

        } else if (role === 'viewer') {
            viewers.add(ws);
            console.log(`[+] Viewer connected  (${viewers.size} total)`);

            // If phone is already connected, tell the viewer immediately
            if (phoneSocket) ws.send(JSON.stringify({ type: 'status', phone: true }));

            ws.on('message', (data) => {
                // Viewer → phone (file list / download requests)
                if (phoneSocket && phoneSocket.readyState === WebSocket.OPEN) {
                    phoneSocket.send(data.toString());
                }
            });

            ws.on('close', () => {
                viewers.delete(ws);
                console.log(`[-] Viewer disconnected  (${viewers.size} remaining)`);
            });
        }
    });
});

function broadcast(msg) {
    for (const v of viewers) {
        if (v.readyState === WebSocket.OPEN) v.send(msg);
    }
}

server.listen(PORT, () => console.log(`ScreenCast relay  →  http://localhost:${PORT}`));
