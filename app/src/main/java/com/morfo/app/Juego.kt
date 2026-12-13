package com.morfo.app

import android.content.Context
import kotlin.math.abs
import kotlin.math.floor

// La física es la misma que tools/simular.py, con la que se verificó que todos los tramos son superables.
object Fis {
    const val H = 16
    const val SUELO = 4
    const val G = 120f
    const val SALTO = 33f
    const val SALTO_HEX = 27f
    const val CAIDA_MAX = 45f
    const val PLANEO = 3f
    const val DT = 1f / 120f
}

enum class Forma(val letra: Char, val w: Float, val h: Float, val nombre: String, val poder: String, val color: Long, val mundo: Int) {
    Q('Q', 1.8f, 1.8f, "Cuadrado", "Toca para saltar. Mantén pulsado para saltar seguido.", 0xFFFFC83D, 1),
    O('O', 0.9f, 0.9f, "Círculo", "Es pequeño: cabe por los túneles bajos donde el cuadrado se atasca.", 0xFFFF7A3D, 2),
    T('T', 1.8f, 1.8f, "Triángulo", "Su punta rompe los muros de cristal. Las demás formas chocan.", 0xFF3DD9FF, 3),
    R('R', 2.4f, 0.9f, "Rectángulo", "Toca para saltar y MANTÉN pulsado para planear sobre los abismos.", 0xFF7CFF6B, 4),
    D('D', 1.8f, 1.8f, "Rombo", "Donde haya techo, toca para subir y correr por él. Toca otra vez para bajar. Si el techo se acaba, bajas solo.", 0xFFFF5FD2, 5),
    H('H', 1.8f, 1.8f, "Hexágono", "Es pesado: al pasar por encima hunde los botones amarillos que abren las puertas.", 0xFFB58CFF, 6);

    companion object {
        fun de(c: Char) = values().first { it.letra == c }
        fun hastaMundo(m: Int) = values().filter { it.mundo <= m }
    }
}

const val VACIO: Byte = 0
const val SOLIDO: Byte = 1
const val CRISTAL: Byte = 2
const val PUERTA: Byte = 3
const val PINCHO: Byte = 4
const val PINCHO_TECHO: Byte = 5
const val BOTON: Byte = 6

data class Tramo(val nombre: String, val mundo: Int, val dif: Int, val largo: Int, val ops: List<List<String>>)

object Tramos {
    private var cache: List<Tramo>? = null

    fun todos(ctx: Context): List<Tramo> = cache ?: leer(ctx).also { cache = it }

    private fun leer(ctx: Context): List<Tramo> {
        val res = ArrayList<Tramo>()
        var nombre = ""; var mundo = 0; var dif = 0; var largo = 0
        var ops = ArrayList<List<String>>()
        fun cerrar() { if (nombre.isNotEmpty()) res += Tramo(nombre, mundo, dif, largo, ops) }
        ctx.assets.open("tramos.txt").bufferedReader().useLines { lineas ->
            for (bruta in lineas) {
                val l = bruta.trim()
                if (l.isEmpty() || l.startsWith("#")) continue
                val p = l.split(Regex("\\s+"))
                if (p[0] == "@") {
                    cerrar()
                    nombre = p[1]; mundo = p[2].toInt(); dif = p[3].toInt(); largo = 0
                    ops = ArrayList()
                } else {
                    if (p[0] == "largo") largo = p[1].toInt() else ops += p
                }
            }
        }
        cerrar()
        return res
    }
}

class Estrella(val x: Float, val y: Float) { var cogida = false }
class Senal(val x: Int, val forma: Forma)

class Nivel(val ancho: Int) {
    val original = ByteArray(ancho * Fis.H)
    val t = ByteArray(ancho * Fis.H)
    val formas = HashMap<Int, Forma>()
    val senales = ArrayList<Senal>()
    val estrellas = ArrayList<Estrella>()
    val controles = ArrayList<Int>()
    val botonesPulsados = HashSet<Int>()
    var fin = 0

    fun get(x: Int, y: Int): Byte = if (x < 0 || x >= ancho || y < 0 || y >= Fis.H) VACIO else t[x * Fis.H + y]
    fun set(x: Int, y: Int, v: Byte) { if (x in 0 until ancho && y in 0 until Fis.H) original[x * Fis.H + y] = v }

    fun aplicar(tr: Tramo, base: Int) {
        for (p in tr.ops) {
            val a = p.drop(1)
            fun n(i: Int) = a[i].toInt()
            when (p[0]) {
                "hueco" -> for (i in 0 until n(1)) for (y in 0 until Fis.SUELO) set(base + n(0) + i, y, VACIO)
                "pinchos" -> for (i in 0 until n(1)) set(base + n(0) + i, Fis.SUELO, PINCHO)
                "pinchost" -> for (i in 0 until n(1)) set(base + n(0) + i, 11, PINCHO_TECHO)
                "bloque" -> for (i in 0 until n(1)) for (y in Fis.SUELO until Fis.SUELO + n(2)) set(base + n(0) + i, y, SOLIDO)
                "plataforma" -> for (i in 0 until n(1)) set(base + n(0) + i, n(2), SOLIDO)
                "tunel" -> for (i in 0 until n(1)) for (y in Fis.SUELO + 1 until Fis.H) set(base + n(0) + i, y, SOLIDO)
                "cristal" -> for (y in Fis.SUELO until Fis.H) set(base + n(0), y, CRISTAL)
                "techo" -> for (i in 0 until n(1)) for (y in 12 until Fis.H) set(base + n(0) + i, y, SOLIDO)
                "boton" -> for (i in 0 until n(1)) set(base + n(0) + i, Fis.SUELO - 1, BOTON)
                "puerta" -> for (y in Fis.SUELO until Fis.H) set(base + n(0), y, PUERTA)
                "forma" -> formas[base + n(0)] = Forma.de(a[1][0])
                "senal" -> senales += Senal(base + n(0), Forma.de(a[1][0]))
                "estrella" -> estrellas += Estrella(base + n(0) + 0.5f, n(1) + 0.5f)
            }
        }
    }

    /** Restaura cristales y puertas desde la columna [desde] (al reaparecer). */
    fun restaurarDesde(desde: Int) {
        for (x in desde.coerceAtLeast(0) until ancho) for (y in 0 until Fis.H) t[x * Fis.H + y] = original[x * Fis.H + y]
        botonesPulsados.removeAll { it >= desde }
    }

    fun abrirPuertasDesde(bx: Int) {
        for (x in bx until (bx + 40).coerceAtMost(ancho)) for (y in 0 until Fis.H) {
            if (t[x * Fis.H + y] == PUERTA) t[x * Fis.H + y] = VACIO
        }
    }
}

data class DefNivel(val mundo: Int, val num: Int) {
    val velocidad: Float get() = 13f + (mundo - 1) * 0.7f + (num - 1) * 0.25f
    val nombre: String get() = "$mundo-$num"
}

object Generador {
    const val MUNDOS = 6
    const val NIVELES = 5

    fun crear(ctx: Context, d: DefNivel): Nivel {
        val todos = Tramos.todos(ctx)
        val rnd = java.util.Random(d.mundo * 100L + d.num)
        val permitidos = todos.filter { it.mundo <= d.mundo && it.dif <= 1 + (d.num + 1) / 2 + (d.mundo - 1) / 2 }
        val delMundo = permitidos.filter { it.mundo == d.mundo }
        val elegidos = ArrayList<Tramo>()
        // El primer nivel de cada mundo empieza enseñando la forma nueva.
        todos.firstOrNull { it.mundo == d.mundo && it.nombre.endsWith("_intro") }?.let { if (d.num == 1 || d.mundo == 1) elegidos += it }
        val cantidad = 4 + d.num + (d.mundo - 1) / 2
        while (elegidos.size < cantidad) {
            val pool = if (delMundo.isNotEmpty() && rnd.nextFloat() < 0.55f) delMundo else permitidos
            val t = pool[rnd.nextInt(pool.size)]
            if (elegidos.lastOrNull() != t) elegidos += t
        }
        val ancho = 12 + elegidos.sumOf { it.largo } + 24
        val n = Nivel(ancho)
        for (x in 0 until ancho) for (y in 0 until Fis.SUELO) n.set(x, y, SOLIDO)
        var base = 12
        for (t in elegidos) {
            n.controles += base
            n.aplicar(t, base)
            base += t.largo
        }
        n.fin = base + 6
        System.arraycopy(n.original, 0, n.t, 0, n.t.size)
        return n
    }
}

enum class Evento { NADA, MUERTE, ESTRELLA, CRISTAL, BOTON, SALTO, FIN, SIN_TECHO }

/** El jugador y la física. Un paso = 1/120 s. */
class Motor(val nivel: Nivel, val velocidad: Float, val formasDisponibles: List<Forma>) {
    var x = 6f
    var y = Fis.SUELO.toFloat()
    var vy = 0f
    var forma = Forma.Q
    var grav = 1
    var suelo = true
    private var prev = false
    var angulo = 0f
    var control = 0
    private var formaControl = Forma.Q
    var intentos = 1
    val eventos = ArrayList<Evento>()
    val rotos = ArrayList<Pair<Int, Int>>()

    private val EPS = 1e-4f

    private fun fl(v: Float) = floor(v.toDouble()).toInt()

    /** Devuelve (choque con sólido, cristales tocados). */
    private fun solapa(px: Float, py: Float, w: Float, h: Float, cristales: MutableList<Pair<Int, Int>>?): Boolean {
        val x0 = fl(px + EPS); val x1 = fl(px + w - EPS)
        val y0 = maxOf(fl(py + EPS), 0); val y1 = minOf(fl(py + h - EPS), Fis.H - 1)
        var choque = false
        for (cx in x0..x1) for (cy in y0..y1) {
            if (cx < 0 || cx >= nivel.ancho) continue
            when (nivel.get(cx, cy)) {
                CRISTAL -> cristales?.add(cx to cy)
                SOLIDO, BOTON, PUERTA -> choque = true
            }
        }
        return choque
    }

    private fun pinchado(w: Float, h: Float): Boolean {
        for (cx in fl(x)..fl(x + w)) for (cy in maxOf(fl(y) - 1, 0) until minOf(fl(y + h) + 1, Fis.H)) {
            val v = nivel.get(cx, cy)
            val (bx0, bx1, by0, by1) = when (v) {
                PINCHO -> listOf(cx + 0.2f, cx + 0.8f, cy.toFloat(), cy + 0.7f)
                PINCHO_TECHO -> listOf(cx + 0.2f, cx + 0.8f, cy + 0.3f, cy + 1f)
                else -> continue
            }
            if (x < bx1 && x + w > bx0 && y < by1 && y + h > by0) return true
        }
        return false
    }

    /** ¿Hay algo sólido encima, entre las columnas x0 y x1, desde la altura desdeY hasta arriba? */
    private fun hayTecho(x0: Float, x1: Float, desdeY: Float): Boolean {
        for (cx in fl(x0)..fl(x1)) for (cy in maxOf(fl(desdeY), 0) until Fis.H) {
            val v = nivel.get(cx, cy)
            if (v == SOLIDO || v == CRISTAL || v == PUERTA) return true
        }
        return false
    }

    private fun enSuelo(): Boolean = solapa(x, y + if (grav > 0) -0.02f else 0.02f, forma.w, forma.h, null)

    /** Cambia de forma si hay sitio. */
    fun cambiar(f: Forma): Boolean {
        if (f == forma) return true
        if (f !in formasDisponibles) return false
        val ny = if (grav > 0) y else y + forma.h - f.h
        val cr = ArrayList<Pair<Int, Int>>()
        if (solapa(x, ny, f.w, f.h, cr) || cr.isNotEmpty()) return false
        forma = f; y = ny
        return true
    }

    fun paso(pulsado: Boolean) {
        val w = forma.w; val h = forma.h
        val justo = pulsado && !prev
        if (suelo) {
            when {
                (forma == Forma.Q || forma == Forma.O || forma == Forma.T) && pulsado -> { vy = Fis.SALTO * grav; suelo = false; eventos += Evento.SALTO }
                forma == Forma.H && pulsado -> { vy = Fis.SALTO_HEX * grav; suelo = false; eventos += Evento.SALTO }
                forma == Forma.R && justo -> { vy = Fis.SALTO * grav; suelo = false; eventos += Evento.SALTO }
                forma == Forma.D && justo -> {
                    // Solo se invierte si hay techo encima: así nunca sale volando sin control.
                    if (grav < 0 || hayTecho(x, x + w + 3, (Fis.SUELO + 2).toFloat())) {
                        grav = -grav; suelo = false; eventos += Evento.SALTO
                    } else eventos += Evento.SIN_TECHO
                }
            }
        }
        prev = pulsado

        // Horizontal
        x += velocidad * Fis.DT
        val cr = ArrayList<Pair<Int, Int>>()
        val choque = solapa(x, y, w, h, cr)
        if (cr.isNotEmpty()) {
            if (forma == Forma.T) romper(cr) else { morir(); return }
        }
        if (choque) { morir(); return }
        for ((gx, gf) in nivel.formas) {
            if (x < gx + 1 && x + w > gx && gf != forma) { morir(); return }
        }

        // Vertical
        vy -= Fis.G * grav * Fis.DT
        if (abs(vy) > Fis.CAIDA_MAX) vy = if (vy > 0) Fis.CAIDA_MAX else -Fis.CAIDA_MAX
        if (forma == Forma.R && pulsado && vy * grav < -Fis.PLANEO) vy = -Fis.PLANEO * grav
        y += vy * Fis.DT
        val cr2 = ArrayList<Pair<Int, Int>>()
        val ch = solapa(x, y, w, h, cr2)
        if (cr2.isNotEmpty() && forma == Forma.T) { romper(cr2); cr2.clear() }
        if (ch || cr2.isNotEmpty()) {
            val haciaSuelo = vy * grav < 0
            y = if (vy < 0) fl(y + EPS) + 1f else fl(y + h - EPS) - h
            val cr3 = ArrayList<Pair<Int, Int>>()
            if (solapa(x, y, w, h, cr3) || cr3.isNotEmpty()) { morir(); return }
            vy = 0f
            suelo = haciaSuelo
        } else {
            suelo = enSuelo()
        }

        // Si se acaba el techo con la gravedad invertida, vuelve sola a la normal
        if (grav < 0 && !hayTecho(x, x + w, y + h - 0.01f)) { grav = 1; suelo = false }

        // El hexágono hunde los botones
        if (forma == Forma.H && suelo && grav > 0) {
            for (cx in fl(x)..fl(x + w)) {
                if (nivel.get(cx, Fis.SUELO - 1) == BOTON && cx !in nivel.botonesPulsados) {
                    nivel.botonesPulsados += cx
                    nivel.abrirPuertasDesde(cx)
                    eventos += Evento.BOTON
                }
            }
        }
        if (pinchado(w, h)) { morir(); return }
        if (y < -3 || y > Fis.H + 3) { morir(); return }

        // Giro visual
        if (!suelo && (forma == Forma.Q || forma == Forma.T || forma == Forma.H)) angulo += 420f * Fis.DT * grav
        else if (forma == Forma.O) angulo += velocidad * Fis.DT * 120f
        else angulo = Math.round(angulo / 90f) * 90f

        // Estrellas
        for (e in nivel.estrellas) {
            if (!e.cogida && e.x > x - 0.3f && e.x < x + w + 0.3f && e.y > y - 0.3f && e.y < y + h + 0.3f) {
                e.cogida = true; eventos += Evento.ESTRELLA
            }
        }
        // Puntos de control
        val c = nivel.controles.lastOrNull { it <= x } ?: 0
        if (c > control && suelo && grav > 0) { control = c; formaControl = forma }
        if (x >= nivel.fin) eventos += Evento.FIN
    }

    private fun romper(cr: List<Pair<Int, Int>>) {
        for ((cx, cy) in cr) {
            // Rompe toda la columna de cristal
            for (yy in 0 until Fis.H) if (nivel.get(cx, yy) == CRISTAL) {
                nivel.t[cx * Fis.H + yy] = VACIO
                rotos += cx to yy
            }
        }
        eventos += Evento.CRISTAL
    }

    var muerto = false
        private set

    private fun morir() {
        muerto = true
        eventos += Evento.MUERTE
    }

    fun reaparecer() {
        val cx = if (control == 0) 6 else control - 2
        nivel.restaurarDesde(cx)
        x = cx.toFloat()
        y = Fis.SUELO.toFloat()
        vy = 0f; grav = 1; suelo = true; prev = true; angulo = 0f
        forma = if (formaControl in formasDisponibles) formaControl else Forma.Q
        // Si la forma guardada no cabe en ese punto, vuelve al cuadrado
        if (solapa(x, y, forma.w, forma.h, null)) forma = Forma.Q
        muerto = false
        intentos++
    }

    val progreso: Float get() = (x / nivel.fin).coerceIn(0f, 1f)
}
