package com.ajedrezia.asistente

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.widget.TextView

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val texto = TextView(this).apply {
            text = "Asistente de Ajedrez v0.1\n\nEtapa 1 correcta:\nla app se instaló y funciona."
            textSize = 22f
            gravity = Gravity.CENTER
            setTextColor(Color.BLACK)
            setPadding(48, 48, 48, 48)
        }
        setContentView(texto)
    }
}
