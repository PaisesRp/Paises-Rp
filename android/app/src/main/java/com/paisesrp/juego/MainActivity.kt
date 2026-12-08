package com.paisesrp.juego

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.*
import okhttp3.*
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class MainActivity : Activity() {

    private val urlServidor = "wss://paises-rp-server.onrender.com"
    private val clienteHttp = OkHttpClient.Builder()
        .connectTimeout(60, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    private var webSocket: WebSocket? = null
    private var conectado = false
    private var posX = 0.0
    private var posZ = 0.0

    private lateinit var txtEstado: TextView
    private lateinit var txtPosicion: TextView
    private lateinit var txtConsola: TextView
    private lateinit var edtNombre: EditText
    private lateinit var spnPais: Spinner
    private lateinit var spnTrabajo: Spinner
    private lateinit var edtMdtObjetivo: EditText
    private lateinit var edtEvento: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#0F172A"))
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(36, 48, 36, 48)
        }
        scroll.addView(root)

        val titulo = TextView(this).apply {
            text = "PAISES RP - MULTIJUGADOR"
            textSize = 22f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#38BDF8"))
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 16)
        }
        root.addView(titulo)

        txtEstado = TextView(this).apply {
            text = "Estado: Desconectado"
            textSize = 15f
            setTextColor(Color.parseColor("#FBBF24"))
            setPadding(24, 20, 24, 20)
            setBackgroundColor(Color.parseColor("#1E293B"))
        }
        root.addView(txtEstado)

        root.addView(crearSeccion("1. Perfil del Ciudadano"))

        edtNombre = EditText(this).apply {
            hint = "Tu nombre en el juego (ej. Erick)"
            setText("Erick")
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
            setBackgroundColor(Color.parseColor("#1E293B"))
            setPadding(24, 24, 24, 24)
        }
        root.addView(edtNombre)

        val paises = arrayOf("Chile", "Mexico", "Argentina", "Colombia", "Espana", "Peru")
        spnPais = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, paises)
            setBackgroundColor(Color.parseColor("#334155"))
        }
        root.addView(spnPais)

        val trabajos = arrayOf("Civil", "Policia", "Medico", "Presidente", "Empresario")
        spnTrabajo = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, trabajos)
            setBackgroundColor(Color.parseColor("#334155"))
        }
        root.addView(spnTrabajo)

        val btnConectar = crearBoton("ENTRAR AL SERVIDOR", "#10B981") {
            conectarServidor()
        }
        root.addView(btnConectar)

        root.addView(crearSeccion("2. Movimiento en Tiempo Real"))

        txtPosicion = TextView(this).apply {
            text = "Coordenadas: X=0.0 | Z=0.0"
            setTextColor(Color.parseColor("#E2E8F0"))
            setPadding(0, 8, 0, 12)
        }
        root.addView(txtPosicion)

        val filaMov = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        filaMov.addView(crearBotonFila("Norte") { mover(0.0, 5.0) })
        filaMov.addView(crearBotonFila("Sur") { mover(0.0, -5.0) })
        filaMov.addView(crearBotonFila("Oeste") { mover(-5.0, 0.0) })
        filaMov.addView(crearBotonFila("Este") { mover(5.0, 0.0) })
        root.addView(filaMov)

        root.addView(crearSeccion("3. MDT Policial y Eventos"))

        edtMdtObjetivo = EditText(this).apply {
            hint = "Nombre del ciudadano a buscar"
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
            setBackgroundColor(Color.parseColor("#1E293B"))
            setPadding(24, 24, 24, 24)
        }
        root.addView(edtMdtObjetivo)

        val btnMdt = crearBoton("BUSCAR EN MDT POLICIAL", "#3B82F6") {
            val objetivo = edtMdtObjetivo.text.toString().trim()
            if (objetivo.isNotEmpty()) {
                enviarJson(JSONObject().apply {
                    put("tipo", "mdt_action")
                    put("accion", "buscar_ciudadano")
                    put("objetivo", objetivo)
                })
            }
        }
        root.addView(btnMdt)

        edtEvento = EditText(this).apply {
            hint = "Mensaje de evento o alerta global"
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
            setBackgroundColor(Color.parseColor("#1E293B"))
            setPadding(24, 24, 24, 24)
        }
        root.addView(edtEvento)

        val btnEvento = crearBoton("ENVIAR EVENTO GLOBAL", "#F59E0B") {
            val texto = edtEvento.text.toString().trim()
            if (texto.isNotEmpty()) {
                enviarJson(JSONObject().apply {
                    put("tipo", "global_event")
                    put("titulo", "Anuncio Oficial")
                    put("descripcion", texto)
                    put("pais", spnPais.selectedItem.toString())
                })
                edtEvento.setText("")
            }
        }
        root.addView(btnEvento)

        val btnRanking = crearBoton("VER RANKING MUNDIAL", "#8B5CF6") {
            enviarJson(JSONObject().apply {
                put("tipo", "get_ranking")
            })
        }
        root.addView(btnRanking)

        root.addView(crearSeccion("4. Registro en Vivo del Servidor"))

        txtConsola = TextView(this).apply {
            text = "Toca 'ENTRAR AL SERVIDOR' para conectarte.\n(Si el servidor estaba dormido, tardara ~50s en despertar)."
            setTextColor(Color.parseColor("#94A3B8"))
            setBackgroundColor(Color.parseColor("#020617"))
            setPadding(24, 24, 24, 24)
            textSize = 13f
        }
        root.addView(txtConsola)

        setContentView(scroll)
    }

    private fun conectarServidor() {
        webSocket?.close(1000, "Reconectando")
        txtEstado.text = "Estado: Conectando con Render..."
        txtEstado.setTextColor(Color.parseColor("#38BDF8"))
        agregarLog("Conectando a $urlServidor ...")

        val nombre = edtNombre.text.toString().ifBlank { "Ciudadano" }
        val pais = spnPais.selectedItem.toString()
        val trabajo = spnTrabajo.selectedItem.toString()

        val request = Request.Builder().url(urlServidor).build()
        webSocket = clienteHttp.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(ws: WebSocket, response: Response) {
                conectado = true
                val join = JSONObject().apply {
                    put("tipo", "join")
                    put("id", "android_${System.currentTimeMillis()}")
                    put("nombre", nombre)
                    put("pais", pais)
                    put("trabajo", trabajo)
                    put("dinero", 1000)
                    put("x", posX)
                    put("y", 0.0)
                    put("z", posZ)
                }
                ws.send(join.toString())
            }

            override fun onMessage(ws: WebSocket, text: String) {
                runOnUiThread {
                    procesarMensaje(text)
                }
            }

            override fun onFailure(ws: WebSocket, t: Throwable, response: Response?) {
                conectado = false
                runOnUiThread {
                    txtEstado.text = "Estado: Error de conexion"
                    txtEstado.setTextColor(Color.parseColor("#EF4444"))
                    agregarLog("Error: ${t.message}")
                }
            }

            override fun onClosed(ws: WebSocket, code: Int, reason: String) {
                conectado = false
                runOnUiThread {
                    txtEstado.text = "Estado: Desconectado"
                    txtEstado.setTextColor(Color.parseColor("#FBBF24"))
                }
            }
        })
    }

    private fun procesarMensaje(raw: String) {
        try {
            val data = JSONObject(raw)
            when (data.optString("tipo")) {
                "welcome" -> {
                    val online = data.optInt("conectados", 1)
                    txtEstado.text = "ONLINE | Jugadores conectados: $online"
                    txtEstado.setTextColor(Color.parseColor("#4ADE80"))
                    agregarLog("Entraste al servidor. Conectados: $online")
                }
                "player_joined" -> {
                    val j = data.optJSONObject("jugador")
                    agregarLog("[+] ${j?.optString("nombre")} (${j?.optString("pais")}) entro al juego.")
                }
                "player_moved" -> {
                    agregarLog("Jugador ${data.optString("id")} se movio a X=${data.optDouble("x")}, Z=${data.optDouble("z")}")
                }
                "mdt_result" -> {
                    if (data.optBoolean("encontrado")) {
                        val d = data.optJSONObject("datos")
                        agregarLog("MDT: ${d?.optString("nombre")} | Pais: ${d?.optString("pais")} | Rol: ${d?.optString("trabajo")}")
                    } else {
                        agregarLog("MDT: Ciudadano no encontrado en linea.")
                    }
                }
                "global_event" -> {
                    agregarLog("EVENTO [${data.optString("pais")}]: ${data.optString("descripcion")}")
                }
                "ranking" -> {
                    agregarLog("Ranking actualizado: ${data.optJSONArray("top")}")
                }
                "player_left" -> {
                    agregarLog("[-] Un jugador salio (${data.optString("id")}).")
                }
            }
        } catch (_: Exception) {
            agregarLog("Mensaje: $raw")
        }
    }

    private fun mover(dx: Double, dz: Double) {
        posX += dx
        posZ += dz
        txtPosicion.text = "Coordenadas: X=$posX | Z=$posZ"
        enviarJson(JSONObject().apply {
            put("tipo", "move")
            put("x", posX)
            put("y", 0.0)
            put("z", posZ)
        })
    }

    private fun enviarJson(json: JSONObject) {
        if (!conectado || webSocket == null) {
            agregarLog("Primero toca ENTRAR AL SERVIDOR.")
            return
        }
        webSocket?.send(json.toString())
    }

    private fun agregarLog(linea: String) {
        val actual = txtConsola.text.toString()
        txtConsola.text = "> $linea\n$actual".take(1800)
    }

    private fun crearSeccion(texto: String): TextView {
        return TextView(this).apply {
            text = texto
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#CBD5E1"))
            setPadding(0, 32, 0, 12)
        }
    }

    private fun crearBoton(texto: String, colorHex: String, accion: () -> Unit): Button {
        return Button(this).apply {
            text = texto
            setBackgroundColor(Color.parseColor(colorHex))
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
            setOnClickListener { accion() }
        }
    }

    private fun crearBotonFila(texto: String, accion: () -> Unit): View {
        val params = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            setMargins(4, 0, 4, 0)
        }
        return Button(this).apply {
            text = texto
            layoutParams = params
            setBackgroundColor(Color.parseColor("#334155"))
            setTextColor(Color.WHITE)
            setOnClickListener { accion() }
        }
    }

    override fun onDestroy() {
        webSocket?.close(1000, "App cerrada")
        super.onDestroy()
    }
}
