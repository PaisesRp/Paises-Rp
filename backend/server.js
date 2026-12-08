const http = require('http');
const { WebSocketServer, WebSocket } = require('ws');
const { Pool } = require('pg');

const PORT = process.env.PORT || 3000;

// Conexión a PostgreSQL (Neon)
const pool = process.env.DATABASE_URL
  ? new Pool({
      connectionString: process.env.DATABASE_URL,
      ssl: { rejectUnauthorized: false }
    })
  : null;

// Servidor HTTP (necesario para que Render mantenga activo el servidor)
const server = http.createServer((req, res) => {
  if (req.url === '/health' || req.url === '/') {
    res.writeHead(200, { 'Content-Type': 'application/json' });
    res.end(JSON.stringify({
      status: 'online',
      juego: 'Paises RP',
      jugadoresConectados: wss.clients.size
    }));
    return;
  }
  res.writeHead(404);
  res.end('Ruta no encontrada');
});

const wss = new WebSocketServer({ server });
const jugadores = new Map(); // id -> datos en memoria

function calcularDistancia(a, b) {
  const dx = (a.x || 0) - (b.x || 0);
  const dy = (a.y || 0) - (b.y || 0);
  const dz = (a.z || 0) - (b.z || 0);
  return Math.sqrt(dx * dx + dy * dy + dz * dz);
}

function enviarATodos(payload, excluirWs = null) {
  const mensaje = JSON.stringify(payload);
  for (const cliente of wss.clients) {
    if (cliente !== excluirWs && cliente.readyState === WebSocket.OPEN) {
      cliente.send(mensaje);
    }
  }
}

wss.on('connection', (ws) => {
  let jugadorActual = null;

  ws.on('message', async (raw) => {
    let data;
    try {
      data = JSON.parse(raw.toString());
    } catch {
      return;
    }

    // 1. Entrada del jugador al servidor
    if (data.tipo === 'join') {
      jugadorActual = {
        id: String(data.id || Date.now()),
        nombre: data.nombre || 'Ciudadano',
        pais: data.pais || 'Neutral',
        trabajo: data.trabajo || 'Civil',
        dinero: Number(data.dinero || 1000),
        x: Number(data.x || 0),
        y: Number(data.y || 0),
        z: Number(data.z || 0),
        ws
      };
      jugadores.set(jugadorActual.id, jugadorActual);

      ws.send(JSON.stringify({
        tipo: 'welcome',
        id: jugadorActual.id,
        conectados: jugadores.size
      }));

      enviarATodos({
        tipo: 'player_joined',
        jugador: {
          id: jugadorActual.id,
          nombre: jugadorActual.nombre,
          pais: jugadorActual.pais,
          trabajo: jugadorActual.trabajo
        }
      }, ws);
    }

    // 2. Sincronización de movimiento en tiempo real
    if (data.tipo === 'move' && jugadorActual) {
      jugadorActual.x = Number(data.x || 0);
      jugadorActual.y = Number(data.y || 0);
      jugadorActual.z = Number(data.z || 0);

      enviarATodos({
        tipo: 'player_moved',
        id: jugadorActual.id,
        x: jugadorActual.x,
        y: jugadorActual.y,
        z: jugadorActual.z
      }, ws);
    }

    // 3. Voz / Chat por proximidad (radio de 30 metros)
    if (data.tipo === 'proximity_voice' && jugadorActual) {
      for (const [, otro] of jugadores) {
        if (otro.id !== jugadorActual.id && otro.ws.readyState === WebSocket.OPEN) {
          const dist = calcularDistancia(jugadorActual, otro);
          if (dist <= 30) {
            otro.ws.send(JSON.stringify({
              tipo: 'proximity_voice',
              de: jugadorActual.id,
              nombre: jugadorActual.nombre,
              distancia: Math.round(dist),
              senal: data.senal
            }));
          }
        }
      }
    }

    // 4. MDT Policial (consulta y multas)
    if (data.tipo === 'mdt_action' && jugadorActual) {
      if (data.accion === 'buscar_ciudadano') {
        const objetivo = Array.from(jugadores.values()).find(
          (j) => j.nombre.toLowerCase() === String(data.objetivo || '').toLowerCase()
        );
        ws.send(JSON.stringify({
          tipo: 'mdt_result',
          encontrado: Boolean(objetivo),
          datos: objetivo
            ? { id: objetivo.id, nombre: objetivo.nombre, pais: objetivo.pais, trabajo: objetivo.trabajo }
            : null
        }));
      } else if (data.accion === 'alerta_global') {
        enviarATodos({
          tipo: 'mdt_alert',
          oficial: jugadorActual.nombre,
          mensaje: data.mensaje || 'Alerta policial en curso'
        });
      }
    }

    // 5. Eventos globales
    if (data.tipo === 'global_event') {
      enviarATodos({
        tipo: 'global_event',
        titulo: data.titulo || 'Evento Global',
        descripcion: data.descripcion || '',
        pais: data.pais || 'Todos'
      });
    }

    // 6. Ranking de jugadores
    if (data.tipo === 'get_ranking') {
      try {
        if (pool) {
          const result = await pool.query(
            'SELECT username, money, level FROM players ORDER BY money DESC LIMIT 10'
          );
          ws.send(JSON.stringify({ tipo: 'ranking', top: result.rows }));
        } else {
          const topLocal = Array.from(jugadores.values())
            .sort((a, b) => b.dinero - a.dinero)
            .slice(0, 10)
            .map(({ id, nombre, pais, dinero }) => ({ id, nombre, pais, dinero }));
          ws.send(JSON.stringify({ tipo: 'ranking', top: topLocal }));
        }
      } catch (err) {
        ws.send(JSON.stringify({ tipo: 'error', mensaje: 'Error al consultar ranking' }));
      }
    }
  });

  ws.on('close', () => {
    if (jugadorActual) {
      jugadores.delete(jugadorActual.id);
      enviarATodos({ tipo: 'player_left', id: jugadorActual.id });
    }
  });
});

server.listen(PORT, () => {
  console.log(`Servidor Paises RP activo en puerto ${PORT}`);
});
