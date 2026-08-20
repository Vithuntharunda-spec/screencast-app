const http = require('http');
const fs = require('fs');
const path = require('path');
const WebSocket = require('ws');

const PORT = 8080;

const server = http.createServer((req, res) => {
    if (req.url === '/' || req.url.startsWith('/viewer.html')) {
        fs.readFile(path.join(__dirname, 'viewer.html'), (err, data) => {
            if (err) {
                res.writeHead(500);
                res.end('Error loading viewer.html');
                return;
            }
            res.writeHead(200, { 'Content-Type': 'text/html' });
            res.end(data);
        });
    } else {
        res.writeHead(404);
        res.end('Not found');
    }
});

const wss = new WebSocket.Server({ server });

const viewers = new Set();
let phoneSocket = null;

wss.on('connection', (ws, req) => {
    const isViewer = req.url && req.url.includes('viewer=1');

    if (isViewer) {
        viewers.add(ws);
        console.log(`Viewer connected. Total viewers: ${viewers.size}`);
        ws.on('close', () => {
            viewers.delete(ws);
            console.log(`Viewer disconnected. Total viewers: ${viewers.size}`);
        });
        return;
    }

    // Anything not tagged ?viewer=1 is treated as the phone's stream connection
    phoneSocket = ws;
    console.log('Phone connected');

    ws.on('message', (data) => {
        for (const viewer of viewers) {
            if (viewer.readyState === WebSocket.OPEN) {
                viewer.send(data);
            }
        }
    });

    ws.on('close', () => {
        console.log('Phone disconnected');
        if (phoneSocket === ws) phoneSocket = null;
    });
});

server.listen(PORT, () => {
    console.log(`Server running at http://localhost:${PORT}`);
    console.log(`Open that URL in a browser on this laptop to view the mirror.`);
    console.log(`Point the Android app at: ws://<this-laptop-LAN-IP>:${PORT}`);
});
