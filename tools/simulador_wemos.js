// Simulador de laboratorio del Wemos D1 mini.
// Emula la trama seq|TIPO|payload|ts|hmac16 del protocolo real para probar
// la app Android sin hardware. Uso: node tools/simulador_wemos.js
// En el emulador: adb reverse tcp:8080 tcp:8080 y conectar a 127.0.0.1:8080.
const net = require('net');
const crypto = require('crypto');

const KEY = process.env.DEVICE_KEY || 'CAMBIA_ESTA_CLAVE_2026';
const PORT = Number(process.env.TCP_PORT || 8080);

function hmac16(base) {
  return crypto.createHmac('sha256', KEY).update(base).digest('hex').slice(0, 16);
}

function frame(seq, type, payload) {
  const ts = Math.floor(Date.now() / 1000);
  const base = `${seq}|${type}|${payload}|${ts}`;
  return `${base}|${hmac16(base)}\n`;
}

let outSeq = 100;

net.createServer((socket) => {
  console.log('cliente conectado', socket.remoteAddress);
  let dist = 15, luz = 250, servo = 90, modo = 'OPEN';

  const timer = setInterval(() => {
    const payload = JSON.stringify({
      seq: outSeq, dist, luz, servo,
      verde: true, rojo: false, emerg: false, modo,
      ts: Math.floor(Date.now() / 1000)
    });
    socket.write(frame(outSeq++, 'TELEMETRIA', payload));
    dist = dist === 15 ? 80 : 15;
    luz = luz === 250 ? 600 : 250;
    servo = servo === 90 ? 0 : 90;
    modo = modo === 'OPEN' ? 'AUTO' : 'OPEN';
  }, 3000);

  let buffer = '';
  socket.on('data', (chunk) => {
    buffer += chunk.toString('utf8');
    let idx;
    while ((idx = buffer.indexOf('\n')) >= 0) {
      const line = buffer.slice(0, idx).trim();
      buffer = buffer.slice(idx + 1);
      if (!line) continue;
      const parts = line.split('|');
      if (parts.length < 5) {
        console.log('trama invalida:', line);
        continue;
      }
      const [seq, type, payload, ts, sig] = parts;
      const base = `${seq}|${type}|${payload}|${ts}`;
      const ok = hmac16(base) === sig.toLowerCase();
      console.log(`rx seq=${seq} type=${type} hmac=${ok ? 'OK' : 'INVALIDO'} payload=${payload}`);
      if (!ok) continue;
      if (type === 'PING') {
        socket.write(frame(seq, 'PONG', '{}'));
      } else if (type === 'CMD') {
        socket.write(frame(seq, 'ACK', '{"ok":true}'));
      }
    }
  });

  socket.on('close', () => {
    clearInterval(timer);
    console.log('cliente desconectado');
  });
  socket.on('error', (e) => console.log('socket error', e.message));
}).listen(PORT, '0.0.0.0', () => {
  console.log(`simulador Wemos escuchando en ${PORT} (clave ${KEY})`);
});
