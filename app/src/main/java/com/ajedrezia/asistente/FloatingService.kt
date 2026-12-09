package com.ajedrezia.asistente

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.TextView
import android.widget.Toast
import kotlin.math.abs

class FloatingService : Service() {

    private lateinit var windowManager: WindowManager
    private var boton: TextView? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        iniciarEnPrimerPlano()
        mostrarBoton()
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
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, notificacion, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(1, notificacion)
        }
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

        vista.setOnClickListener {
            Toast.makeText(this, "Botón flotante funcionando", Toast.LENGTH_SHORT).show()
        }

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
        boton?.let { windowManager.removeView(it) }
        boton = null
        super.onDestroy()
    }
}
