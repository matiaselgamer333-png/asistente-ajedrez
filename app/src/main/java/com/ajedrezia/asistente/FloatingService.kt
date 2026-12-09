package com.ajedrezia.asistente

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Color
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
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs

class FloatingService : Service() {

    private lateinit var windowManager: WindowManager
    private val handler = Handler(Looper.getMainLooper())
    private var boton: TextView? = null
    private var vistaPrevia: View? = null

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

    // Esconde el boton, espera medio segundo y toma la captura.
    private fun capturarSinBoton(accion: (Bitmap?) -> Unit) {
        cerrarVistaPrevia()
        boton?.visibility = View.INVISIBLE
        handler.postDelayed({
            val bmp = try {
                obtenerCaptura()
            } catch (e: Exception) {
                null
            }
            boton?.visibility = View.VISIBLE
            accion(bmp)
        }, 500)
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
                    mostrarMensaje("Piezas aprendidas: 12 de 12 ✓\n\nAhora haz una jugada y usa \"Leer posición\".", false)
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

    private fun iniciarCalibracion() {
        if (calibrando) return
        calibrando = true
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
        agregarPanel(capa)
    }

    private fun mostrarMensaje(mensaje: String, monoespaciado: Boolean) {
        cerrarVistaPrevia()
        val d = resources.displayMetrics.density
        val texto = TextView(this).apply {
            text = mensaje
            textSize = if (monoespaciado) 15f else 16f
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
        agregarPanel(capa)
    }

    private fun agregarPanel(capa: View) {
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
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
    }

    private fun mostrarBoton() {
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
        pantalla?.release()
        lector?.close()
        proyeccion?.stop()
        ultimaCaptura = null
        super.onDestroy()
    }
}
