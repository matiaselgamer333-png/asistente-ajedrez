package com.ajedrezia.asistente

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

class FlechaView(
    context: Context,
    private val x1: Float,
    private val y1: Float,
    private val x2: Float,
    private val y2: Float
) : View(context) {

    private val d = resources.displayMetrics.density
    private val linea = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#E6E040FB")
        style = Paint.Style.STROKE
        strokeWidth = 12 * d
        strokeCap = Paint.Cap.ROUND
    }
    private val relleno = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#E6E040FB")
        style = Paint.Style.FILL
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val pos = IntArray(2)
        getLocationOnScreen(pos)
        canvas.translate(-pos[0].toFloat(), -pos[1].toFloat())

        val ang = atan2((y2 - y1).toDouble(), (x2 - x1).toDouble())
        val largoPunta = 46 * d
        val baseX = x2 - (largoPunta * 0.8 * cos(ang)).toFloat()
        val baseY = y2 - (largoPunta * 0.8 * sin(ang)).toFloat()

        canvas.drawCircle(x1, y1, 14 * d, relleno)
        canvas.drawLine(x1, y1, baseX, baseY, linea)

        val path = Path()
        path.moveTo(x2, y2)
        path.lineTo(
            x2 - (largoPunta * cos(ang - 0.5)).toFloat(),
            y2 - (largoPunta * sin(ang - 0.5)).toFloat()
        )
        path.lineTo(
            x2 - (largoPunta * cos(ang + 0.5)).toFloat(),
            y2 - (largoPunta * sin(ang + 0.5)).toFloat()
        )
        path.close()
        canvas.drawPath(path, relleno)
    }
}

class FloatingService : Service() {

    private lateinit var windowManager: WindowManager
    private val handler = Handler(Looper.getMainLooper())
    private var boton: TextView? = null
    private var vistaPrevia: View? = null
    private var flecha: View? = null
    private val quitarFlecha = Runnable { cerrarFlecha() }

    private val motor by lazy { StockfishEngine(this) }

    private var calibracion: CalibracionView? = null
    private var botonListo: TextView? = null
    private var calibrando = false
    private var tableroGuardado: Tablero? = null

    private var proyeccion: MediaProjection? = null
    private var pantalla: VirtualDisplay? = null
    private var lector: ImageReader? = null
    private var ultimaCaptura: Bitmap? = null
    private var anchoPantalla = 0
    private var altoPantalla = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        iniciarEnPrimerPlano()
        mostrarBoton()
        iniciarCaptura()
    }

    private fun iniciarEnPrimerPlano() {
        val canalId = "asistente_canal"
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(canalId, "Asistente de Ajedrez", NotificationManager.IMPORTANCE_LOW)
        )
        val notificacion = Notification.Builder(this, canalId)
            .setContentTitle("Asistente de Ajedrez activo")
            .setContentText("El botón flotante está visible")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .build()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(1, notificacion, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(1, notificacion)
        }
    }

    private fun iniciarCaptura() {
        try {
            val datos = CaptureHolder.data
            if (datos == null) {
                mostrarMensaje("Falta el permiso de captura.\nVuelve a la app y usa el botón 2.", false)
                return
            }
            if (Build.VERSION.SDK_INT >= 30) {
                val r = windowManager.maximumWindowMetrics.bounds
                anchoPantalla = r.width()
                altoPantalla = r.height()
            } else {
                val dm = DisplayMetrics()
                @Suppress("DEPRECATION")
                windowManager.defaultDisplay.getRealMetrics(dm)
                anchoPantalla = dm.widthPixels
                altoPantalla = dm.heightPixels
            }

            val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val p = mpm.getMediaProjection(CaptureHolder.resultCode, datos)
            p.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() {
                    stopSelf()
                }
            }, handler)
            proyeccion = p

            val l = ImageReader.newInstance(anchoPantalla, altoPantalla, PixelFormat.RGBA_8888, 2)
            lector = l
            pantalla = p.createVirtualDisplay(
                "captura",
                anchoPantalla,
                altoPantalla,
                resources.displayMetrics.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                l.surface,
                null,
                null
            )
        } catch (e: Exception) {
            mostrarMensaje("Error al iniciar la captura:\n${e.message}", false)
        }
    }

    private fun obtenerCaptura(): Bitmap? {
        val l = lector ?: return ultimaCaptura
        val imagen = try {
            l.acquireLatestImage()
        } catch (e: Exception) {
            null
        }
        if (imagen != null) {
            try {
                val plano = imagen.planes[0]
                val anchoFila = plano.rowStride / plano.pixelStride
                val grande = Bitmap.createBitmap(anchoFila, altoPantalla, Bitmap.Config.ARGB_8888)
                grande.copyPixelsFromBuffer(plano.buffer)
                ultimaCaptura = if (anchoFila != anchoPantalla) {
                    val recorte = Bitmap.createBitmap(grande, 0, 0, anchoPantalla, altoPantalla)
                    grande.recycle()
                    recorte
                } else {
                    grande
                }
            } finally {
                imagen.close()
            }
        }
        return ultimaCaptura
    }

    // Esconde el boton y la flecha antes de tomar la captura.
    private fun capturarSinBoton(esperaMs: Long = 500L, accion: (Bitmap?) -> Unit) {
        cerrarVistaPrevia()
        cerrarFlecha()
        boton?.visibility = View.INVISIBLE
        handler.postDelayed({
            val bmp = try {
                obtenerCaptura()
            } catch (e: Exception) {
                null
            }
            boton?.visibility = View.VISIBLE
            accion(bmp)
        }, esperaMs)
    }

    private fun tableroActual(): Tablero {
        return tableroGuardado ?: Tablero(0, (altoPantalla * 0.272).toInt(), anchoPantalla)
    }

    private fun alTocar() {
        if (calibrando) return
        if (vistaPrevia != null) {
            cerrarVistaPrevia()
        } else {
            mostrarMenu()
        }
    }

    private fun aprenderPiezas() {
        capturarSinBoton { bmp ->
            if (bmp == null) {
                mostrarMensaje("No se pudo capturar la pantalla.", false)
            } else {
                val error = BoardRecognizer.aprender(bmp, tableroActual())
                if (error == null) {
                    mostrarMensaje("Piezas aprendidas: 12 de 12 ✓\n\nYa puedes usar \"4. Mejor jugada\".", false)
                } else {
                    mostrarMensaje("No se pudo aprender:\n$error", false)
                }
            }
        }
    }

    private fun leerPosicion() {
        if (!BoardRecognizer.listo()) {
            mostrarMensaje("Primero usa \"Aprender piezas\"\ncon la posición inicial.", false)
            return
        }
        capturarSinBoton { bmp ->
            if (bmp == null) {
                mostrarMensaje("No se pudo capturar la pantalla.", false)
            } else {
                val g = BoardRecognizer.leer(bmp, tableroActual())
                val dibujo = StringBuilder()
                for (f in 0 until 8) {
                    for (c in 0 until 8) {
                        dibujo.append(if (g[f][c] == ' ') '.' else g[f][c]).append(' ')
                    }
                    dibujo.append('\n')
                }
                val fen = BoardRecognizer.aFen(g)
                val texto = "Así leí el tablero (como se ve en pantalla):\n\n$dibujo\n" +
                    (if (fen != null) "FEN:\n$fen" else "No encontré un rey de cada color.\nRevisa la calibración.")
                mostrarMensaje(texto, true)
            }
        }
    }

    private fun calcularMejorJugada(milisegundos: Int, nombreModo: String) {
        if (!BoardRecognizer.listo()) {
            mostrarMensaje("Primero usa \"Aprender piezas\"\ncon la posición inicial.", false)
            return
        }
        // Android necesita un instante para entregar un fotograma nuevo después
        // de ocultar la superposición; 500 ms evita analizar una captura vieja.
        val esperaCaptura = if (milisegundos <= 500) 500L else 500L
        capturarSinBoton(esperaCaptura) { bmp ->
            if (bmp == null) {
                mostrarMensaje("No se pudo capturar la pantalla.", false, true)
                return@capturarSinBoton
            }
            Thread {
                try {
                    val g = BoardRecognizer.leer(bmp, tableroActual())
                    val fen = BoardRecognizer.aFen(g)
                    handler.post {
                        if (fen == null) {
                            mostrarMensaje("No encontré un rey de cada color.\nRevisa la calibración.", false, true)
                        } else {
                            mostrarMensaje("Pensando ($nombreModo)...", false, true)
                            Thread {
                                try {
                                    val r = motor.mejorJugada(fen, milisegundos)
                                    handler.post { mostrarResultado(fen, r) }
                                } catch (e: Exception) {
                                    handler.post { mostrarMensaje("Error del motor:\n${e.message ?: "error desconocido"}", false, true) }
                                }
                            }.start()
                        }
                    }
                } catch (e: Exception) {
                    handler.post { mostrarMensaje("No se pudo leer el tablero:\n${e.message ?: "error desconocido"}", false, true) }
                }
            }.start()
        }
    }

    private fun ejecutarUnaJugada() {
        if (AjedrezAccessibilityService.instancia == null) {
            mostrarMensaje("Activa primero el servicio de accesibilidad de Asistente Ajedrez.", false)
            try {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                })
            } catch (e: Exception) {
            }
            return
        }
        if (!BoardRecognizer.listo()) {
            mostrarMensaje("Primero usa \"Aprender piezas\"\ncon la posición inicial.", false)
            return
        }
        capturarSinBoton { bmp ->
            if (bmp == null) {
                mostrarMensaje("No se pudo capturar la pantalla.", false, true)
                return@capturarSinBoton
            }
            Thread {
                try {
                    val g = BoardRecognizer.leer(bmp, tableroActual())
                    val fen = BoardRecognizer.aFen(g)
                    handler.post {
                        if (fen == null) {
                            mostrarMensaje("No encontré un rey de cada color.\nRevisa la calibración.", false, true)
                        } else {
                            mostrarMensaje("Calculando una jugada para confirmar...", false, true)
                            Thread {
                                try {
                                    val r = motor.mejorJugada(fen, 500)
                                    handler.post {
                                        try {
                                            val j = r.jugada
                                            if (j == null || j.length < 4) {
                                                mostrarMensaje(r.error ?: "El motor no dio ninguna jugada.", false, true)
                                            } else {
                                                mostrarConfirmacionJugada(fen, j, r.evaluacion)
                                            }
                                        } catch (e: Exception) {
                                            mostrarMensaje("No se pudo preparar la jugada:\n${e.message ?: "error desconocido"}", false, true)
                                        }
                                    }
                                } catch (e: Exception) {
                                    handler.post {
                                        mostrarMensaje("Error del motor:\n${e.message ?: "error desconocido"}", false, true)
                                    }
                                }
                            }.start()
                        }
                    }
                } catch (e: Exception) {
                    handler.post { mostrarMensaje("No se pudo leer el tablero:\n${e.message ?: "error desconocido"}", false, true) }
                }
            }.start()
        }
    }

    private fun mostrarConfirmacionJugada(fen: String, jugada: String, evaluacion: String) {
        val blancasAbajo = fen.split(" ")[1] == "w"
        val t = tableroActual()
        val casilla = t.lado / 8f
        fun centro(archivo: Int, rango: Int): Pair<Float, Float> {
            val col = if (blancasAbajo) archivo else 7 - archivo
            val fila = if (blancasAbajo) 8 - rango else rango - 1
            return Pair(t.x + (col + 0.5f) * casilla, t.y + (fila + 0.5f) * casilla)
        }
        val a1 = jugada[0] - 'a'
        val r1 = jugada[1] - '0'
        val a2 = jugada[2] - 'a'
        val r2 = jugada[3] - '0'
        if (a1 !in 0..7 || a2 !in 0..7 || r1 !in 1..8 || r2 !in 1..8) {
            mostrarMensaje("Jugada no entendida: $jugada", false, true)
            return
        }
        val desde = centro(a1, r1)
        val hasta = centro(a2, r2)
        cerrarVistaPrevia()
        val d = resources.displayMetrics.density
        val capa = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding((18 * d).toInt(), (18 * d).toInt(), (18 * d).toInt(), (12 * d).toInt())
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#EE000000"))
                setStroke((2 * d).toInt(), Color.WHITE)
                cornerRadius = 12 * d
            }
        }
        capa.addView(TextView(this).apply {
            text = "¿Ejecutar una sola jugada?\n\n${jugada.substring(0, 2)} → ${jugada.substring(2, 4)}" +
                if (evaluacion.isNotEmpty()) "\nEvaluación: $evaluacion" else ""
            textSize = 19f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding((8 * d).toInt(), (8 * d).toInt(), (8 * d).toInt(), (14 * d).toInt())
        })
        capa.addView(Button(this).apply {
            text = "Ejecutar jugada"
            setOnClickListener {
                cerrarVistaPrevia()
                mostrarMensaje("Ejecutando $jugada...", false, true)
                try {
                    val servicio = AjedrezAccessibilityService.instancia
                    if (servicio == null) {
                        mostrarMensaje("El servicio de accesibilidad se desconectó. Actívalo de nuevo y vuelve a intentar.", false, true)
                    } else {
                        servicio.arrastrar(desde.first, desde.second, hasta.first, hasta.second) { ok ->
                            handler.post {
                                if (ok) mostrarMensaje("Gesto enviado: $jugada\nRevisa que el bot haya respondido.", false, true)
                                else mostrarMensaje("Android canceló el gesto. No se hizo la jugada.", false, true)
                            }
                        }
                    }
                } catch (e: Exception) {
                    mostrarMensaje("No se pudo enviar el gesto:\n${e.message ?: "error desconocido"}", false, true)
                }
            }
        })
        capa.addView(Button(this).apply {
            text = "Cancelar"
            setOnClickListener { cerrarVistaPrevia() }
        })
        agregarPanel(capa, true)
    }

    private fun mostrarResultado(fen: String, r: Resultado) {
        val j = r.jugada
        if (j == null || j.length < 4) {
            mostrarMensaje(r.error ?: "El motor no dio ninguna jugada.", false, true)
            return
        }
        // El turno del FEN es "w" cuando tus piezas blancas estan abajo en pantalla.
        val blancasAbajo = fen.split(" ")[1] == "w"
        val t = tableroActual()
        val casilla = t.lado / 8f

        fun centro(archivo: Int, rango: Int): Pair<Float, Float> {
            val col = if (blancasAbajo) archivo else 7 - archivo
            val fila = if (blancasAbajo) 8 - rango else rango - 1
            return Pair(t.x + (col + 0.5f) * casilla, t.y + (fila + 0.5f) * casilla)
        }

        val a1 = j[0] - 'a'
        val r1 = j[1] - '0'
        val a2 = j[2] - 'a'
        val r2 = j[3] - '0'
        if (a1 !in 0..7 || a2 !in 0..7 || r1 !in 1..8 || r2 !in 1..8) {
            mostrarMensaje("Jugada no entendida: $j", false, true)
            return
        }
        val desde = centro(a1, r1)
        val hasta = centro(a2, r2)
        mostrarFlecha(desde.first, desde.second, hasta.first, hasta.second)

        val corona = if (j.length > 4) "\n(corona a ${j[4].uppercaseChar()})" else ""
        val eval = if (r.evaluacion.isNotEmpty()) "\nEvaluación: ${r.evaluacion}" else ""
        mostrarMensaje(
            "Mejor jugada: ${j.substring(0, 2)} → ${j.substring(2, 4)}$corona$eval",
            false,
            true
        )
    }

    private fun mostrarFlecha(x1: Float, y1: Float, x2: Float, y2: Float) {
        cerrarFlecha()
        val v = FlechaView(this, x1, y1, x2, y2)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
        }
        windowManager.addView(v, params)
        flecha = v
        handler.removeCallbacks(quitarFlecha)
        handler.postDelayed(quitarFlecha, 20000)
    }

    private fun cerrarFlecha() {
        handler.removeCallbacks(quitarFlecha)
        flecha?.let {
            try {
                windowManager.removeView(it)
            } catch (e: Exception) {
            }
        }
        flecha = null
    }

    private fun iniciarCalibracion() {
        if (calibrando) return
        calibrando = true
        cerrarFlecha()
        boton?.visibility = View.INVISIBLE
        val d = resources.displayMetrics.density

        val cal = CalibracionView(this)
        val pCal = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
        }
        windowManager.addView(cal, pCal)
        calibracion = cal

        val listo = TextView(this).apply {
            text = "✔ Listo: el marco cubre el tablero"
            textSize = 16f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding((20 * d).toInt(), (14 * d).toInt(), (20 * d).toInt(), (14 * d).toInt())
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#FF2E7D32"))
                setStroke((2 * d).toInt(), Color.WHITE)
                cornerRadius = 12 * d
            }
            setOnClickListener { terminarCalibracion() }
        }
        val pListo = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = (80 * d).toInt()
        }
        windowManager.addView(listo, pListo)
        botonListo = listo
    }

    private fun terminarCalibracion() {
        val cal = calibracion
        if (cal != null) {
            val t = cal.tablero()
            val pos = IntArray(2)
            cal.getLocationOnScreen(pos)
            tableroGuardado = Tablero(t.x + pos[0], t.y + pos[1], t.lado)
        }
        calibracion?.let {
            try {
                windowManager.removeView(it)
            } catch (e: Exception) {
            }
        }
        botonListo?.let {
            try {
                windowManager.removeView(it)
            } catch (e: Exception) {
            }
        }
        calibracion = null
        botonListo = null
        calibrando = false
        boton?.visibility = View.VISIBLE
        val t = tableroGuardado
        if (t != null) {
            mostrarMensaje("Tablero guardado ✓\nPosición: ${t.x}, ${t.y}\nTamaño: ${t.lado} px", false)
        }
    }

    private fun botonMenu(texto: String, accion: () -> Unit): TextView {
        val d = resources.displayMetrics.density
        return TextView(this).apply {
            text = texto
            textSize = 18f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding((24 * d).toInt(), (14 * d).toInt(), (24 * d).toInt(), (14 * d).toInt())
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#FF2E7D32"))
                cornerRadius = 10 * d
            }
            setOnClickListener { accion() }
        }
    }

    private fun mostrarMenu() {
        cerrarVistaPrevia()
        val d = resources.displayMetrics.density
        val capa = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((16 * d).toInt(), (16 * d).toInt(), (16 * d).toInt(), (8 * d).toInt())
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#EE000000"))
                setStroke((2 * d).toInt(), Color.WHITE)
                cornerRadius = 12 * d
            }
        }
        val opciones = listOf(
            botonMenu("1. Calibrar tablero") {
                cerrarVistaPrevia()
                iniciarCalibracion()
            },
            botonMenu("2. Aprender piezas") { aprenderPiezas() },
            botonMenu("3. Leer posición") { leerPosicion() },
            botonMenu("4. Mejor jugada (precisa)") { calcularMejorJugada(1500, "precisa") },
            botonMenu("5. Mejor jugada (rápida)") { calcularMejorJugada(500, "rápida") },
            botonMenu("6. Ejecutar una jugada") { ejecutarUnaJugada() },
            botonMenu("Cerrar") { cerrarVistaPrevia() }
        )
        for (b in opciones) {
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            lp.setMargins(0, 0, 0, (8 * d).toInt())
            capa.addView(b, lp)
        }
        agregarPanel(capa, false)
    }

    private fun mostrarMensaje(mensaje: String, monoespaciado: Boolean, abajo: Boolean = false) {
        cerrarVistaPrevia()
        val d = resources.displayMetrics.density
        val texto = TextView(this).apply {
            text = mensaje
            textSize = if (monoespaciado) 15f else 18f
            if (monoespaciado) typeface = Typeface.MONOSPACE
            setTextColor(Color.WHITE)
            gravity = if (monoespaciado) Gravity.START else Gravity.CENTER
            setPadding((8 * d).toInt(), (8 * d).toInt(), (8 * d).toInt(), (8 * d).toInt())
        }
        val capa = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding((12 * d).toInt(), (12 * d).toInt(), (12 * d).toInt(), (12 * d).toInt())
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#EE000000"))
                setStroke((2 * d).toInt(), Color.WHITE)
                cornerRadius = 12 * d
            }
            addView(texto)
            addView(TextView(context).apply {
                text = "Toca para cerrar"
                textSize = 13f
                setTextColor(Color.LTGRAY)
                gravity = Gravity.CENTER
            })
            setOnClickListener { cerrarVistaPrevia() }
        }
        agregarPanel(capa, abajo)
    }

    private fun agregarPanel(capa: View, abajo: Boolean) {
        val d = resources.displayMetrics.density
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            if (abajo) {
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                y = (90 * d).toInt()
             } else {
                gravity = Gravity.CENTER
            }
        }
        windowManager.addView(capa, params)
        vistaPrevia = capa
    }

    private fun cerrarVistaPrevia() {
        vistaPrevia?.let {
            try {
                windowManager.removeView(it)
            } catch (e: Exception) {
            }
        }
        vistaPrevia = null
    }    private fun mostrarBoton() {
        val densidad = resources.displayMetrics.density
        val tamano = (64 * densidad).toInt()

        val vista = TextView(this).apply {
            text = "♞"
            textSize = 28f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#CC2E7D32"))
                setStroke((2 * densidad).toInt(), Color.WHITE)
            }
        }

        val params = WindowManager.LayoutParams(
            tamano,
            tamano,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = (120 * densidad).toInt()
        }

        var inicioX = 0
        var inicioY = 0
        var toqueX = 0f
        var toqueY = 0f
        var movido = false

        vista.setOnClickListener { alTocar() }

        vista.setOnTouchListener { v, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    inicioX = params.x
                    inicioY = params.y
                    toqueX = ev.rawX
                    toqueY = ev.rawY
                    movido = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (ev.rawX - toqueX).toInt()
                    val dy = (ev.rawY - toqueY).toInt()
                    if (abs(dx) > 10 || abs(dy) > 10) movido = true
                    params.x = inicioX + dx
                    params.y = inicioY + dy
                    windowManager.updateViewLayout(v, params)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!movido) v.performClick()
                    true
                }
                else -> false
            }
        }

        windowManager.addView(vista, params)
        boton = vista
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        cerrarVistaPrevia()
        cerrarFlecha()
        calibracion?.let {
            try {
                windowManager.removeView(it)
            } catch (e: Exception) {
            }
        }
        botonListo?.let {
            try {
                windowManager.removeView(it)
            } catch (e: Exception) {
            }
        }
        boton?.let {
            try {
                windowManager.removeView(it)
            } catch (e: Exception) {
            }
        }
        boton = null
        Thread { motor.detener() }.start()
        pantalla?.release()
        lector?.close()
        proyeccion?.stop()
        ultimaCaptura = null
        super.onDestroy()
    }
}         
