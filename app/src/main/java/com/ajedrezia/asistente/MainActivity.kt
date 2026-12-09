package com.ajedrezia.asistente

import android.app.Activity
import android.content.Intent
import android.graphics.Color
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val titulo = TextView(this).apply {
            text = "Asistente de Ajedrez v0.2\n\nEtapa 2: botón flotante"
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
            text = "2. Mostrar botón flotante"
            setOnClickListener {
                if (!Settings.canDrawOverlays(this@MainActivity)) {
                    Toast.makeText(
                        this@MainActivity,
                        "Primero da el permiso (botón 1)",
                        Toast.LENGTH_LONG
                    ).show()
                } else {
                    val servicio = Intent(this@MainActivity, FloatingService::class.java)
                    if (Build.VERSION.SDK_INT >= 26) {
                        startForegroundService(servicio)
                    } else {
                        startService(servicio)
                    }
                    Toast.makeText(
                        this@MainActivity,
                        "Listo. Sal de la app y verás el botón verde.",
                        Toast.LENGTH_LONG
                    ).show()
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

    override fun onResume() {
        super.onResume()
        estado.text = if (Settings.canDrawOverlays(this)) {
            "Permiso de ventana flotante: ACTIVADO ✓"
        } else {
            "Permiso de ventana flotante: falta darlo"
        }
    }
}
