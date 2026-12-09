package com.ajedrezia.asistente

import android.content.Context
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter

class Resultado(val jugada: String?, val evaluacion: String, val error: String?)

class StockfishEngine(private val contexto: Context) {

    private var proceso: Process? = null
    private var entrada: BufferedReader? = null
    private var salida: BufferedWriter? = null

    private fun enviar(texto: String) {
        salida?.write(texto + "\n")
        salida?.flush()
    }

    private fun esperar(clave: String): Boolean {
        val lector = entrada ?: return false
        while (true) {
            val linea = lector.readLine() ?: return false
            if (linea.startsWith(clave)) return true
        }
    }

    // Arranca el motor. Devuelve null si todo salio bien, o el texto del problema.
    @Synchronized
    fun iniciar(): String? {
        if (proceso != null) return null
        try {
            val ruta = File(contexto.applicationInfo.nativeLibraryDir, "libstockfish.so")
            if (!ruta.exists()) return "No se encontro el motor en:\n${ruta.path}"
            val p = ProcessBuilder(ruta.absolutePath)
                .redirectErrorStream(true)
                .start()
            proceso = p
            entrada = BufferedReader(InputStreamReader(p.inputStream))
            salida = BufferedWriter(OutputStreamWriter(p.outputStream))

            enviar("uci")
            if (!esperar("uciok")) {
                detener()
                return "El motor no respondio al protocolo UCI."
            }
            enviar("setoption name Threads value 2")
            enviar("setoption name Hash value 32")
            enviar("isready")
            if (!esperar("readyok")) {
                detener()
                return "El motor no termino de prepararse."
            }
            return null
        } catch (e: Exception) {
            detener()
            return "Error al iniciar el motor:\n${e.message}"
        }
    }

    // Calcula la mejor jugada. Hay que llamarlo fuera del hilo principal.
    @Synchronized
    fun mejorJugada(fen: String, milisegundos: Int): Resultado {
        val error = iniciar()
        if (error != null) return Resultado(null, "", error)
        try {
            enviar("position fen $fen")
            enviar("go movetime $milisegundos")
            val lector = entrada ?: return Resultado(null, "", "Motor no disponible.")
            var evaluacion = ""
            val patron = Regex("score (cp|mate) (-?\\d+)")
            while (true) {
                val linea = lector.readLine()
                    ?: return Resultado(null, "", "El motor se cerro de forma inesperada.")
                if (linea.startsWith("info") && linea.contains(" score ")) {
                    val m = patron.find(linea)
                    if (m != null) {
                        val valor = m.groupValues[2].toInt()
                        evaluacion = if (m.groupValues[1] == "cp") {
                            String.format("%+.2f", valor / 100.0)
                        } else {
                            "mate en ${Math.abs(valor)}"
                        }
                    }
                }
                if (linea.startsWith("bestmove")) {
                    val partes = linea.split(" ")
                    val jugada = if (partes.size > 1) partes[1] else null
                    if (jugada == null || jugada == "(none)") {
                        return Resultado(null, evaluacion, "No hay jugadas posibles (fin de partida).")
                    }
                    return Resultado(jugada, evaluacion, null)
                }
            }
        } catch (e: Exception) {
            return Resultado(null, "", "Error al calcular:\n${e.message}")
        }
    }

    @Synchronized
    fun detener() {
        try {
            enviar("quit")
        } catch (e: Exception) {
        }
        try {
            proceso?.destroy()
        } catch (e: Exception) {
        }
        proceso = null
        entrada = null
        salida = null
    }
}
