package com.ajedrezia.asistente

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent

/**
 * Ejecuta un único arrastre sobre el tablero. No contiene un bucle automático:
 * cada gesto debe ser solicitado explícitamente por FloatingService.
 */
class AjedrezAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var instancia: AjedrezAccessibilityService? = null
            private set
    }

    private val handler = Handler(Looper.getMainLooper())

    override fun onServiceConnected() {
        super.onServiceConnected()
        instancia = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    fun arrastrar(
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
        duracionMs: Long = 280L,
        alTerminar: (Boolean) -> Unit
    ) {
        try {
            val path = Path().apply {
                moveTo(x1, y1)
                lineTo(x2, y2)
            }
            val gesto = GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(path, 0L, duracionMs))
                .build()
            val enviado = dispatchGesture(
                gesto,
                object : GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        alTerminar(true)
                    }

                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        alTerminar(false)
                    }
                },
                handler
            )
            if (!enviado) alTerminar(false)
        } catch (e: Exception) {
            alTerminar(false)
        }
    }

    override fun onDestroy() {
        if (instancia === this) instancia = null
        super.onDestroy()
    }
}
