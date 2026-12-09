package com.ajedrezia.asistente

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View
import kotlin.math.max
import kotlin.math.min

class CalibracionView(context: Context) : View(context) {

    private var x = 0f
    private var y = 0f
    private var lado = 0f
    private var iniciado = false

    private var modo = 0 // 0 = nada, 1 = mover, 2 = cambiar tamaño
    private var ultimoX = 0f
    private var ultimoY = 0f

    private val densidad = resources.displayMetrics.density

    private val borde = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.RED
        style = Paint.Style.STROKE
        strokeWidth = 3 * densidad
    }
    private val lineas = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(150, 255, 0, 0)
        style = Paint.Style.STROKE
        strokeWidth = 1 * densidad
    }
    private val tirador = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(220, 255, 0, 0)
        style = Paint.Style.FILL
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (!iniciado && w > 0 && h > 0) {
            // Posicion inicial segun tu juego: tablero de borde a borde,
            // empezando al 27% de la altura de la pantalla.
            lado = w.toFloat()
            x = 0f
            y = h * 0.272f
            iniciado = true
        }
    }

    fun tablero(): Tablero = Tablero(x.toInt(), y.toInt(), lado.toInt())

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val casilla = lado / 8f
        for (i in 1 until 8) {
            canvas.drawLine(x + i * casilla, y, x + i * casilla, y + lado, lineas)
            canvas.drawLine(x, y + i * casilla, x + lado, y + i * casilla, lineas)
        }
        canvas.drawRect(x, y, x + lado, y + lado, borde)
        canvas.drawCircle(x + lado, y + lado, 22 * densidad, tirador)
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        when (ev.action) {
            MotionEvent.ACTION_DOWN -> {
                ultimoX = ev.rawX
                ultimoY = ev.rawY
                val cercaX = ev.x - (x + lado)
                val cercaY = ev.y - (y + lado)
                val radio = 50 * densidad
                modo = if (cercaX * cercaX + cercaY * cercaY < radio * radio) {
                    2
                } else if (ev.x in x..(x + lado) && ev.y in y..(y + lado)) {
                    1
                } else {
                    0
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = ev.rawX - ultimoX
                val dy = ev.rawY - ultimoY
                ultimoX = ev.rawX
                ultimoY = ev.rawY
                if (modo == 1) {
                    x += dx
                    y += dy
                } else if (modo == 2) {
                    lado += (dx + dy) / 2f
                }
                lado = max(200f, min(lado, width.toFloat()))
                x = max(0f, min(x, width - lado))
                y = max(0f, min(y, height - lado))
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP -> {
                modo = 0
                return true
            }
        }
        return true
    }
}
