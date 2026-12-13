package com.ajedrezia.asistente

import android.content.Context

object Almacen {

    private const val ARCHIVO = "asistente_datos"

    fun guardarTablero(ctx: Context, t: Tablero) {
        ctx.getSharedPreferences(ARCHIVO, Context.MODE_PRIVATE).edit()
            .putString("tablero", "${t.x},${t.y},${t.lado}")
            .apply()
    }

    fun cargarTablero(ctx: Context): Tablero? {
        val s = ctx.getSharedPreferences(ARCHIVO, Context.MODE_PRIVATE)
            .getString("tablero", null) ?: return null
        val p = s.split(",")
        if (p.size != 3) return null
        val x = p[0].toIntOrNull() ?: return null
        val y = p[1].toIntOrNull() ?: return null
        val lado = p[2].toIntOrNull() ?: return null
        return Tablero(x, y, lado)
    }

    fun guardarPiezas(ctx: Context) {
        val sb = StringBuilder()
        for ((letra, valores) in BoardRecognizer.plantillas) {
            sb.append(letra).append(':').append(valores.joinToString(",")).append(';')
        }
        ctx.getSharedPreferences(ARCHIVO, Context.MODE_PRIVATE).edit()
            .putString("piezas", sb.toString())
            .apply()
    }

    // Devuelve true si se cargaron las 12 piezas.
    fun cargarPiezas(ctx: Context): Boolean {
        val s = ctx.getSharedPreferences(ARCHIVO, Context.MODE_PRIVATE)
            .getString("piezas", null) ?: return false
        val cargadas = HashMap<Char, FloatArray>()
        for (bloque in s.split(';')) {
            if (bloque.length < 3) continue
            val letra = bloque[0]
            val datos = bloque.substring(2).split(',')
            cargadas[letra] = FloatArray(datos.size) { datos[it].toFloatOrNull() ?: 0f }
        }
        if (cargadas.size != 12) return false
        BoardRecognizer.plantillas.clear()
        BoardRecognizer.plantillas.putAll(cargadas)
        return true
    }
}
