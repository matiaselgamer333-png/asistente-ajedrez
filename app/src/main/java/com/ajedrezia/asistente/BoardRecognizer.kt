package com.ajedrezia.asistente

import android.graphics.Bitmap
import kotlin.math.abs

class Tablero(val x: Int, val y: Int, val lado: Int)

object BoardRecognizer {

    private const val N = 16
    private const val UMBRAL_VACIO = 8f
    val plantillas = HashMap<Char, FloatArray>()

    fun listo(): Boolean = plantillas.size == 12

    private fun nombre(fila: Int, col: Int): String = "${'a' + col}${8 - fila}"

    // Convierte una casilla en dos mapas de 16x16: pixeles oscuros y pixeles blancos.
    // Asi no depende del color de fondo de la casilla ni de los resaltados.
    private fun caracteristicas(bmp: Bitmap, t: Tablero, fila: Int, col: Int): FloatArray {
        val casilla = t.lado / 8.0
        val x0 = t.x + col * casilla
        val y0 = t.y + fila * casilla
        val f = FloatArray(N * N * 2)
        for (i in 0 until N) {
            for (j in 0 until N) {
                // Se ignoran las esquinas donde el juego dibuja numeros y letras
                if ((i < 4 && j < 4) || (i >= 12 && j >= 12)) continue
                var oscuros = 0
                var blancos = 0
                for (si in 0 until 3) {
                    for (sj in 0 until 3) {
                        val px = (x0 + (j + (sj + 0.5) / 3.0) * casilla / N).toInt()
                        val py = (y0 + (i + (si + 0.5) / 3.0) * casilla / N).toInt()
                        if (px < 0 || py < 0 || px >= bmp.width || py >= bmp.height) continue
                        val c = bmp.getPixel(px, py)
                        val r = (c shr 16) and 0xFF
                        val g = (c shr 8) and 0xFF
                        val b = c and 0xFF
                        if (maxOf(r, g, b) < 90) {
                            oscuros++
                        } else if (minOf(r, g, b) > 235) {
                            blancos++
                        }
                    }
                }
                f[i * N + j] = oscuros / 9f
                f[N * N + i * N + j] = blancos / 9f
            }
        }
        return f
    }

    // Aprende las 12 piezas desde la posicion inicial (blancas abajo).
    // Devuelve null si todo salio bien, o un texto con el problema.
    fun aprender(bmp: Bitmap, t: Tablero): String? {
        val suma = HashMap<Char, FloatArray>()
        val cuenta = HashMap<Char, Int>()
        val fondo = "rnbqkbnr"
        for (fila in 0 until 8) {
            for (col in 0 until 8) {
                val pieza: Char? = when (fila) {
                    0 -> fondo[col]
                    1 -> 'p'
                    6 -> 'P'
                    7 -> fondo[col].uppercaseChar()
                    else -> null
                }
                val f = caracteristicas(bmp, t, fila, col)
                val total = f.sum()
                if (pieza == null) {
                    if (total >= UMBRAL_VACIO) {
                        return "La casilla ${nombre(fila, col)} deberia estar vacia. Ajusta el marco o usa la posicion inicial."
                    }
                } else {
                    if (total < UMBRAL_VACIO) {
                        return "No se ve pieza en ${nombre(fila, col)}. Ajusta el marco o usa la posicion inicial."
                    }
                    val s = suma.getOrPut(pieza) { FloatArray(f.size) }
                    for (i in f.indices) s[i] += f[i]
                    cuenta[pieza] = (cuenta[pieza] ?: 0) + 1
                }
            }
        }
        plantillas.clear()
        for ((p, s) in suma) {
            val n = cuenta[p] ?: 1
            plantillas[p] = FloatArray(s.size) { s[it] / n }
        }
        return null
    }

    private fun clasificar(f: FloatArray): Char {
        if (f.sum() < UMBRAL_VACIO) return ' '
        val oscurosObservados = f.sliceArray(0 until N * N).sum()
        val blancosObservados = f.sliceArray(N * N until N * N * 2).sum()
        val contrasteObservado = blancosObservados - oscurosObservados
        var mejor = ' '
        var mejorDist = Float.MAX_VALUE
        for ((letra, p) in plantillas) {
            var d = 0f
            for (i in f.indices) d += abs(f[i] - p[i])
            // Los peones blancos y negros tienen una silueta muy parecida.
            // Añadimos el contraste de tinta para evitar cruzar el color.
            val oscurosPlantilla = p.sliceArray(0 until N * N).sum()
            val blancosPlantilla = p.sliceArray(N * N until N * N * 2).sum()
            val contrastePlantilla = blancosPlantilla - oscurosPlantilla
            d += abs(contrasteObservado - contrastePlantilla) * 2f
            if (d < mejorDist) {
                mejorDist = d
                mejor = letra
            }
        }
        return mejor
    }

    // Lee las 64 casillas tal como se ven en pantalla (fila 0 = arriba).
    fun leer(bmp: Bitmap, t: Tablero): Array<CharArray> {
        val g = Array(8) { CharArray(8) { ' ' } }
        for (fila in 0 until 8) {
            for (col in 0 until 8) {
                g[fila][col] = clasificar(caracteristicas(bmp, t, fila, col))
            }
        }
        return g
    }

    // Convierte la lectura a FEN. Devuelve null si no hay exactamente un rey de cada color.
    // El turno es el del jugador (el color que esta abajo). El enroque se supone
    // si el rey y la torre estan en su casilla inicial.
    fun aFen(g: Array<CharArray>): String? {
        var blancasArriba = 0
        var blancasAbajo = 0
        for (f in 0 until 8) {
            for (c in 0 until 8) {
                if (g[f][c].isUpperCase()) {
                    if (f < 4) blancasArriba++ else blancasAbajo++
                }
            }
        }
        val blancasEnBase = blancasAbajo >= blancasArriba

        val tab = Array(8) { CharArray(8) { ' ' } }
        for (f in 0 until 8) {
            for (c in 0 until 8) {
                if (blancasEnBase) tab[f][c] = g[f][c] else tab[7 - f][7 - c] = g[f][c]
            }
        }

        var reyesBlancos = 0
        var reyesNegros = 0
        for (f in 0 until 8) {
            for (c in 0 until 8) {
                if (tab[f][c] == 'K') reyesBlancos++
                if (tab[f][c] == 'k') reyesNegros++
            }
        }
        if (reyesBlancos != 1 || reyesNegros != 1) return null

        val sb = StringBuilder()
        for (f in 0 until 8) {
            var vacias = 0
            for (c in 0 until 8) {
                val p = tab[f][c]
                if (p == ' ') {
                    vacias++
                } else {
                    if (vacias > 0) {
                        sb.append(vacias)
                        vacias = 0
                    }
                    sb.append(p)
                }
            }
            if (vacias > 0) sb.append(vacias)
            if (f < 7) sb.append('/')
        }

        val enroque = StringBuilder()
        if (tab[7][4] == 'K') {
            if (tab[7][7] == 'R') enroque.append('K')
            if (tab[7][0] == 'R') enroque.append('Q')
        }
        if (tab[0][4] == 'k') {
            if (tab[0][7] == 'r') enroque.append('k')
            if (tab[0][0] == 'r') enroque.append('q')
        }
        if (enroque.isEmpty()) enroque.append('-')

        val turno = if (blancasEnBase) "w" else "b"
        return "$sb $turno $enroque - 0 1"
    }
}
