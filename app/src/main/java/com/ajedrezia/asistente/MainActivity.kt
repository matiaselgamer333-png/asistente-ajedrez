package com.ajedrezia.asistente

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var estado: TextView
    private val codigoCaptura = 100

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val titulo = TextView(this).apply {
            text = "Asistente de Ajedrez v0.3\n\nEtapa 3: captura de pantalla"
            textSize = 22f
            gravity = Gravity.CENTER
            setTextColor(Color.BLACK)
        }

        estado = TextView(this).apply {
            textSize = 16f
            gravity = Gravity.CENTER
            setTextColor(Color.DKGRAY)
            setPadding(0, 32, 0, 32)
        }

        val botonPermiso = Button(this).apply {
            text = "1. Dar permiso de ventana flotante"
            setOnClickListener {
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
                startActivity(intent)
            }
        }

        val botonIniciar = Button(this).apply {
            text = "2. Permitir captura y mostrar botón"
            setOnClickListener {
                if (!Settings.canDrawOverlays(this@MainActivity)) {
                    Toast.makeText(
                        this@MainActivity,
                        "Primero da el permiso (botón 1)",
                        Toast.LENGTH_LONG
                    ).show()
                } else {
                    val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE)
                        as MediaProjectionManager
                    startActivityForResult(mpm.createScreenCaptureIntent(), codigoCaptura)
                }
            }
        }

        val botonDetener = Button(this).apply {
            text = "3. Quitar botón flotante"
            setOnClickListener {
                stopService(Intent(this@MainActivity, FloatingService::class.java))
            }
        }

        val capa = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(48, 48, 48, 48)
            addView(titulo)
            addView(estado)
            addView(botonPermiso)
            addView(botonIniciar)
            addView(botonDetener)
        }
        setContentView(capa)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == codigoCaptura) {
            if (resultCode == RESULT_OK && data != null) {
                CaptureHolder.resultCode = resultCode
                CaptureHolder.data = data
                val servicio = Intent(this, FloatingService::class.java)
                if (Build.VERSION.SDK_INT >= 26) {
                    startForegroundService(servicio)
                } else {
                    startService(servicio)
                }
                Toast.makeText(
                    this,
                    "Listo. Sal de la app y toca el botón verde en tu juego.",
                    Toast.LENGTH_LONG
                ).show()
            } else {
                Toast.makeText(this, "No se dio permiso de captura", Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        estado.text = if (Settings.canDrawOverlays(this)) {
            "Permiso de ventana flotante: ACTIVADO ✓"
        } else {
            "Permiso de ventana flotante: falta darlo"
        }
    }
}
