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
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs

class FloatingService : Service() {

    private lateinit var windowManager: WindowManager
    private var boton: TextView? = null
    private var vistaPrevia: View? = null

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
                mostrarVistaPrevia("Falta el permiso de captura.\nVuelve a la app y usa el botón 2.", null)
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
            }, Handler(Looper.getMainLooper()))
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
            mostrarVistaPrevia("Error al iniciar la captura:\n${e.message}", null)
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

    private fun alTocar() {
        if (vistaPrevia != null) {
            cerrarVistaPrevia()
            return
        }
        val bmp = try {
            obtenerCaptura()
        } catch (e: Exception) {
            null
        }
        if (bmp == null) {
            mostrarVistaPrevia("No se pudo capturar la pantalla.\nToca para cerrar.", null)
        } else {
            mostrarVistaPrevia(
                "Captura correcta: ${bmp.width} x ${bmp.height} px\nToca para cerrar",
                bmp
            )
        }
    }

    private fun mostrarVistaPrevia(mensaje: String, bmp: Bitmap?) {
        cerrarVistaPrevia()
        val d = resources.displayMetrics.density

        val texto = TextView(this).apply {
            text = mensaje
            textSize = 16f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, (8 * d).toInt())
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
        }
        if (bmp != null) {
            val ancho = (resources.displayMetrics.widthPixels * 0.6).toInt()
            val alto = (ancho.toFloat() * bmp.height / bmp.width).toInt()
            val imagen = ImageView(this).apply {
                setImageBitmap(bmp)
                scaleType = ImageView.ScaleType.FIT_CENTER
            }
            capa.addView(imagen, LinearLayout.LayoutParams(ancho, alto))
        }
        capa.setOnClickListener { cerrarVistaPrevia() }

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
            y = (200 * densidad).toInt()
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
        cerrarVistaPrevia()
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
