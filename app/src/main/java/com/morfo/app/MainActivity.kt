package com.morfo.app

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// ------------------------------------------------------------------ progreso guardado

object Progreso {
    private fun p(c: Context) = c.getSharedPreferences("morfo", Context.MODE_PRIVATE)
    fun estrellas(c: Context, d: DefNivel) = p(c).getInt("e_${d.mundo}_${d.num}", -1)
    fun total(c: Context, d: DefNivel) = p(c).getInt("t_${d.mundo}_${d.num}", 0)
    fun completado(c: Context, d: DefNivel) = estrellas(c, d) >= 0
    fun guardar(c: Context, d: DefNivel, cogidas: Int, total: Int) {
        if (cogidas > estrellas(c, d)) p(c).edit().putInt("e_${d.mundo}_${d.num}", cogidas).putInt("t_${d.mundo}_${d.num}", total).apply()
    }
    fun desbloqueado(c: Context, d: DefNivel): Boolean = when {
        d.mundo == 1 && d.num == 1 -> true
        d.num > 1 -> completado(c, DefNivel(d.mundo, d.num - 1))
        else -> completado(c, DefNivel(d.mundo - 1, Generador.NIVELES))
    }
    fun formaVista(c: Context, f: Forma) = p(c).getBoolean("vista_${f.letra}", false)
    fun marcarVista(c: Context, f: Forma) = p(c).edit().putBoolean("vista_${f.letra}", true).apply()
}

// ------------------------------------------------------------------ colores de cada mundo

data class Paleta(val cielo1: Color, val cielo2: Color, val bloque: Color, val borde: Color, val nombre: String)

val PALETAS = listOf(
    Paleta(Color(0xFF1B2A6B), Color(0xFF3F7BD9), Color(0xFF2E3B8F), Color(0xFF7FA8FF), "Llanura Cuadrada"),
    Paleta(Color(0xFF4A1C10), Color(0xFFD9682E), Color(0xFF7A2E14), Color(0xFFFFA36B), "Túneles Redondos"),
    Paleta(Color(0xFF0B2B3B), Color(0xFF2391B5), Color(0xFF134A5E), Color(0xFF8BE6FF), "Cuevas de Cristal"),
    Paleta(Color(0xFF2B1B4A), Color(0xFFE0784F), Color(0xFF4A2660), Color(0xFFFFB38A), "Abismos del Atardecer"),
    Paleta(Color(0xFF14061F), Color(0xFF6B1F7A), Color(0xFF3A0F45), Color(0xFFFF8BE8), "Mundo al Revés"),
    Paleta(Color(0xFF111318), Color(0xFF4A4F5C), Color(0xFF2A2D35), Color(0xFFB9A3FF), "Fortaleza Pesada")
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        setContent { App() }
    }
}

@Composable
fun App() {
    var jugando by remember { mutableStateOf<DefNivel?>(null) }
    var partida by remember { mutableIntStateOf(0) }
    val j = jugando
    // "partida" cambia en cada entrada: así el mapa se refresca y "Repetir" reinicia el nivel desde cero.
    androidx.compose.runtime.key(partida) {
        if (j == null) {
            PantallaMapa { jugando = it; partida++ }
        } else {
            BackHandler { jugando = null; partida++ }
            PantallaJuego(j, onSalir = { jugando = null; partida++ }, onSiguiente = { siguiente -> jugando = siguiente; partida++ })
        }
    }
}

// ------------------------------------------------------------------ dibujo de formas

fun DrawScope.dibujarForma(f: Forma, centro: Offset, ancho: Float, alto: Float, color: Color, angulo: Float = 0f, invertido: Boolean = false) {
    rotate(angulo, centro) {
        val l = centro.x - ancho / 2; val t = centro.y - alto / 2
        when (f) {
            Forma.Q -> {
                drawRoundRect(color, Offset(l, t), Size(ancho, alto), CornerRadius(ancho * 0.12f))
                drawRoundRect(Color(0x55000000), Offset(l + ancho * 0.22f, t + alto * 0.22f), Size(ancho * 0.56f, alto * 0.56f), CornerRadius(ancho * 0.08f), style = Stroke(ancho * 0.07f))
            }
            Forma.O -> {
                drawCircle(color, ancho / 2, centro)
                drawCircle(Color(0x66000000), ancho * 0.12f, Offset(centro.x + ancho * 0.22f, centro.y))
            }
            Forma.T -> {
                val p = Path().apply { moveTo(centro.x + ancho / 2, centro.y); lineTo(l, t); lineTo(l, t + alto); close() }
                drawPath(p, color)
            }
            Forma.R -> {
                drawRoundRect(color, Offset(l, t), Size(ancho, alto), CornerRadius(alto * 0.3f))
                drawLine(Color(0x55000000), Offset(l + ancho * 0.2f, centro.y), Offset(l + ancho * 0.8f, centro.y), alto * 0.12f)
            }
            Forma.D -> {
                val p = Path().apply { moveTo(centro.x, t); lineTo(l + ancho, centro.y); lineTo(centro.x, t + alto); lineTo(l, centro.y); close() }
                drawPath(p, color)
                if (invertido) drawCircle(Color(0x88FFFFFF), ancho * 0.1f, centro)
            }
            Forma.H -> {
                val p = Path()
                for (i in 0 until 6) {
                    val a = PI / 3 * i
                    val px = centro.x + ancho / 2 * cos(a).toFloat(); val py = centro.y + alto / 2 * sin(a).toFloat()
                    if (i == 0) p.moveTo(px, py) else p.lineTo(px, py)
                }
                p.close()
                drawPath(p, color)
                drawCircle(Color(0x44000000), ancho * 0.16f, centro)
            }
        }
    }
}

@Composable
fun IconoForma(f: Forma, tam: Int = 36, color: Color = Color(f.color)) {
    Canvas(Modifier.size(tam.dp)) {
        val s = size.minDimension * 0.8f
        val (w, h) = if (f == Forma.R) s to s * 0.4f else s to s
        dibujarForma(f, center, w, h, color)
    }
}

// ------------------------------------------------------------------ mapa

@Composable
fun PantallaMapa(onJugar: (DefNivel) -> Unit) {
    val ctx = LocalContext.current
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF0E1330), Color(0xFF2A1B4F))))) {
        Column(Modifier.safeDrawingPadding().padding(horizontal = 16.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Forma.values().forEach { IconoForma(it, 26) }
                Text("  MORFO", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Black)
                Text("   la aventura de las formas", color = Color(0xFFB8B8E8), fontSize = 15.sp)
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                for (m in 1..Generador.MUNDOS) {
                    val pal = PALETAS[m - 1]
                    val forma = Forma.values()[m - 1]
                    val abierto = Progreso.desbloqueado(ctx, DefNivel(m, 1))
                    Column(
                        Modifier.width(210.dp).clip(RoundedCornerShape(20.dp))
                            .background(Brush.verticalGradient(listOf(pal.cielo1, pal.cielo2)))
                            .padding(14.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconoForma(forma, 40, if (abierto) Color(forma.color) else Color(0xFF555555))
                            Column(Modifier.padding(start = 8.dp)) {
                                Text("Mundo $m", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                                Text(pal.nombre, color = Color(0xDDFFFFFF), fontSize = 12.sp)
                            }
                        }
                        Text(if (abierto) "Nueva forma: ${forma.nombre}" else "🔒 Supera el mundo anterior", color = Color(0xCCFFFFFF), fontSize = 12.sp, modifier = Modifier.padding(vertical = 8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            for (n in 1..Generador.NIVELES) {
                                val d = DefNivel(m, n)
                                val ok = Progreso.desbloqueado(ctx, d)
                                val e = Progreso.estrellas(ctx, d)
                                Box(
                                    Modifier.size(34.dp).clip(CircleShape)
                                        .background(if (e >= 0) Color(forma.color) else if (ok) Color(0x55FFFFFF) else Color(0x33000000))
                                        .clickable(enabled = ok) { onJugar(d) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(if (ok) "$n" else "🔒", color = if (e >= 0) Color.Black else Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                }
                            }
                        }
                        val conEstrellas = (1..Generador.NIVELES).sumOf { maxOf(Progreso.estrellas(ctx, DefNivel(m, it)), 0) }
                        val total = (1..Generador.NIVELES).sumOf { Progreso.total(ctx, DefNivel(m, it)) }
                        if (total > 0) Text("⭐ $conEstrellas / $total", color = Color(0xFFFFE27A), fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "Toca la pantalla para usar el poder de tu forma. Cambia de forma con los botones de abajo durante el juego.",
                color = Color(0xAAFFFFFF), fontSize = 12.sp
            )
        }
    }
}

// ------------------------------------------------------------------ juego

private class Particula(var x: Float, var y: Float, var vx: Float, var vy: Float, var vida: Float, val color: Color)

@Composable
fun PantallaJuego(d: DefNivel, onSalir: () -> Unit, onSiguiente: (DefNivel?) -> Unit) {
    val ctx = LocalContext.current
    val pal = PALETAS[d.mundo - 1]
    val formas = remember(d) { Forma.hastaMundo(d.mundo) }
    val motor = remember(d) { Motor(Generador.crear(ctx, d), d.velocidad, formas) }
    var tick by remember(d) { mutableIntStateOf(0) }
    var pulsado by remember(d) { mutableStateOf(false) }
    var pausaMuerte by remember(d) { mutableStateOf(0f) }
    var terminado by remember(d) { mutableStateOf(false) }
    val nueva = Forma.values()[d.mundo - 1]
    var presentando by remember(d) { mutableStateOf(!Progreso.formaVista(ctx, nueva)) }
    val particulas = remember(d) { ArrayList<Particula>() }
    var destello by remember(d) { mutableStateOf(0f) }
    var formaRechazada by remember(d) { mutableStateOf(0f) }
    var aviso by remember(d) { mutableStateOf("") }
    var avisoTiempo by remember(d) { mutableStateOf(0f) }

    fun chispas(x: Float, y: Float, color: Color, n: Int) {
        repeat(n) {
            val a = Math.random() * 2 * PI
            val v = 4 + Math.random() * 10
            particulas += Particula(x, y, (cos(a) * v).toFloat(), (sin(a) * v).toFloat(), 0.6f, color)
        }
    }

    LaunchedEffect(d) {
        var anterior = 0L
        var acumulado = 0f
        while (true) {
            withFrameNanos { ahora ->
                val dt = if (anterior == 0L) 0f else ((ahora - anterior) / 1e9f).coerceAtMost(0.1f)
                anterior = ahora
                if (!presentando && !terminado) {
                    if (motor.muerto) {
                        pausaMuerte -= dt
                        if (pausaMuerte <= 0f) motor.reaparecer()
                    } else {
                        acumulado += dt
                        while (acumulado >= Fis.DT && !motor.muerto && !terminado) {
                            motor.paso(pulsado)
                            acumulado -= Fis.DT
                            for (e in motor.eventos) when (e) {
                                Evento.MUERTE -> { pausaMuerte = 0.7f; destello = 1f; chispas(motor.x + motor.forma.w / 2, motor.y + motor.forma.h / 2, Color(motor.forma.color), 26) }
                                Evento.ESTRELLA -> chispas(motor.x + 1, motor.y + 1, Color(0xFFFFE27A), 12)
                                Evento.CRISTAL -> motor.rotos.forEach { (cx, cy) -> if (Math.random() < 0.5) chispas(cx + 0.5f, cy + 0.5f, Color(0xFFBFF4FF), 2) }.also { motor.rotos.clear() }
                                Evento.BOTON -> chispas(motor.x + 1, Fis.SUELO.toFloat(), Color(0xFFFFD43B), 16)
                                Evento.SIN_TECHO -> { aviso = "¡Aquí no hay techo! El rombo solo sube donde hay techo."; avisoTiempo = 1.6f }
                                Evento.FIN -> {
                                    if (!terminado) {
                                        terminado = true
                                        Progreso.guardar(ctx, d, motor.nivel.estrellas.count { it.cogida }, motor.nivel.estrellas.size)
                                    }
                                }
                                else -> {}
                            }
                            motor.eventos.clear()
                        }
                    }
                }
                val it2 = particulas.iterator()
                while (it2.hasNext()) {
                    val p = it2.next()
                    p.x += p.vx * dt; p.y += p.vy * dt; p.vy -= 20f * dt; p.vida -= dt
                    if (p.vida <= 0) it2.remove()
                }
                destello = (destello - dt * 3f).coerceAtLeast(0f)
                formaRechazada = (formaRechazada - dt * 3f).coerceAtLeast(0f)
                avisoTiempo = (avisoTiempo - dt).coerceAtLeast(0f)
                tick++
            }
        }
    }

    Box(Modifier.fillMaxSize().background(pal.cielo1)) {
        // Zona de juego: toda la pantalla detecta la pulsación
        Canvas(
            Modifier.fillMaxSize().pointerInput(d) {
                awaitPointerEventScope {
                    while (true) {
                        val ev = awaitPointerEvent()
                        pulsado = ev.changes.any { it.pressed }
                    }
                }
            }
        ) {
            if (tick < 0) return@Canvas // leer tick hace que se redibuje en cada fotograma
            val ts = size.height / Fis.H
            val camX = motor.x - size.width / ts * 0.3f
            fun sx(x: Float) = (x - camX) * ts
            fun sy(y: Float) = size.height - y * ts

            // Cielo y formas de fondo
            drawRect(Brush.verticalGradient(listOf(pal.cielo1, pal.cielo2)))
            for (i in 0 until 14) {
                val bx = ((i * 9.7f - camX * 0.25f) % 130f + 130f) % 130f
                val fx = bx * ts * 0.35f
                val fy = size.height * (0.15f + (i * 37 % 50) / 100f)
                dibujarForma(Forma.values()[i % 6], Offset(fx, fy), ts * 2.5f, ts * 2.5f, Color(0x14FFFFFF), angulo = i * 23f)
            }

            val n = motor.nivel
            val x0 = (camX).toInt() - 1
            val x1 = (camX + size.width / ts).toInt() + 2
            for (cx in x0..x1) {
                if (cx < 0 || cx >= n.ancho) continue
                for (cy in 0 until Fis.H) {
                    val v = n.get(cx, cy)
                    val l = sx(cx.toFloat()); val t = sy(cy + 1f)
                    when (v) {
                        SOLIDO -> {
                            drawRect(pal.bloque, Offset(l, t), Size(ts + 0.5f, ts + 0.5f))
                            val arriba = n.get(cx, cy + 1)
                            if (arriba != SOLIDO && arriba != BOTON) drawRect(pal.borde, Offset(l, t), Size(ts + 0.5f, ts * 0.18f))
                            val abajo = n.get(cx, cy - 1)
                            if (cy > 0 && abajo != SOLIDO) drawRect(pal.borde, Offset(l, t + ts * 0.82f), Size(ts + 0.5f, ts * 0.18f))
                        }
                        CRISTAL -> {
                            drawRect(Color(0x6687E8FF), Offset(l, t), Size(ts, ts))
                            drawLine(Color(0xCCFFFFFF), Offset(l + ts * 0.2f, t + ts * 0.8f), Offset(l + ts * 0.7f, t + ts * 0.15f), ts * 0.08f)
                        }
                        PUERTA -> {
                            drawRect(Color(0xFF3A3A44), Offset(l, t), Size(ts, ts))
                            drawRect(Color(0xFFFFD43B), Offset(l + ts * 0.35f, t), Size(ts * 0.3f, ts))
                        }
                        PINCHO -> {
                            val p = Path().apply { moveTo(l, t + ts); lineTo(l + ts / 2, t + ts * 0.15f); lineTo(l + ts, t + ts); close() }
                            drawPath(p, Color(0xFFF2F2F2))
                        }
                        PINCHO_TECHO -> {
                            val p = Path().apply { moveTo(l, t); lineTo(l + ts / 2, t + ts * 0.85f); lineTo(l + ts, t); close() }
                            drawPath(p, Color(0xFFF2F2F2))
                        }
                        BOTON -> {
                            drawRect(pal.bloque, Offset(l, t), Size(ts + 0.5f, ts + 0.5f))
                            val hundido = cx in n.botonesPulsados
                            drawRect(if (hundido) Color(0xFF9C7F10) else Color(0xFFFFD43B), Offset(l, t + if (hundido) ts * 0.5f else 0f), Size(ts + 0.5f, ts * 0.5f))
                        }
                    }
                }
            }
            // Puertas de forma
            for ((gx, gf) in n.formas) {
                if (gx < x0 || gx > x1) continue
                val l = sx(gx.toFloat())
                drawRect(Color(gf.color).copy(alpha = 0.28f), Offset(l, sy(Fis.H.toFloat())), Size(ts, sy(Fis.SUELO.toFloat()) - sy(Fis.H.toFloat())))
                for (k in 0..3) dibujarForma(gf, Offset(l + ts / 2, sy(Fis.SUELO + 2f + k * 3f)), ts * 0.9f, ts * (if (gf == Forma.R) 0.4f else 0.9f), Color(gf.color))
            }
            // Señales
            for (s in n.senales) {
                if (s.x < x0 || s.x > x1) continue
                val l = sx(s.x.toFloat())
                drawRect(Color(0xFF8B6B4A), Offset(l + ts * 0.45f, sy(Fis.SUELO + 3f)), Size(ts * 0.15f, ts * 3f))
                drawRoundRect(Color(0xEEFFFFFF), Offset(l - ts * 0.5f, sy(Fis.SUELO + 5.2f)), Size(ts * 2f, ts * 2f), CornerRadius(ts * 0.3f))
                dibujarForma(s.forma, Offset(l + ts * 0.5f, sy(Fis.SUELO + 4.2f)), ts * 1.3f, ts * (if (s.forma == Forma.R) 0.6f else 1.3f), Color(s.forma.color))
            }
            // Estrellas
            for (e in n.estrellas) {
                if (e.cogida || e.x < x0 || e.x > x1) continue
                val c = Offset(sx(e.x), sy(e.y))
                val r = ts * 0.55f
                val p = Path()
                for (i in 0 until 10) {
                    val a = -PI / 2 + i * PI / 5 + tick * 0.03
                    val rr = if (i % 2 == 0) r else r * 0.45f
                    val px = c.x + (cos(a) * rr).toFloat(); val py = c.y + (sin(a) * rr).toFloat()
                    if (i == 0) p.moveTo(px, py) else p.lineTo(px, py)
                }
                p.close()
                drawPath(p, Color(0xFFFFE27A))
            }
            // Meta
            val meta = sx(n.fin.toFloat())
            for (k in 0 until 24) {
                val cy = k / 2; val col = k % 2
                drawRect(if ((cy + col) % 2 == 0) Color.White else Color.Black, Offset(meta + col * ts * 0.5f, sy(Fis.SUELO + 1f + cy)), Size(ts * 0.5f, ts))
            }
            // Jugador
            if (!motor.muerto) {
                val f = motor.forma
                val c = Offset(sx(motor.x + f.w / 2), sy(motor.y + f.h / 2))
                drawRoundRect(Color(0x33000000), Offset(c.x - f.w * ts / 2, sy(if (motor.grav > 0) Fis.SUELO.toFloat() else 12f) - ts * 0.1f), Size(f.w * ts, ts * 0.2f), CornerRadius(ts * 0.1f))
                dibujarForma(f, c, f.w * ts, f.h * ts, Color(f.color), angulo = motor.angulo, invertido = motor.grav < 0)
            }
            // Partículas
            for (p in particulas) drawCircle(p.color.copy(alpha = (p.vida / 0.6f).coerceIn(0f, 1f)), ts * 0.18f, Offset(sx(p.x), sy(p.y)))
            if (destello > 0) drawRect(Color.White.copy(alpha = destello * 0.35f))
            if (formaRechazada > 0) drawRect(Color.Red.copy(alpha = formaRechazada * 0.2f))
        }

        // Barra superior
        Row(
            Modifier.fillMaxWidth().safeDrawingPadding().padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(38.dp).clip(CircleShape).background(Color(0x55000000)).clickable { onSalir() }, contentAlignment = Alignment.Center) {
                Text("✕", color = Color.White, fontSize = 18.sp)
            }
            Text("  ${d.nombre}", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Box(Modifier.padding(horizontal = 12.dp).weight(1f).height(8.dp).clip(RoundedCornerShape(4.dp)).background(Color(0x44FFFFFF))) {
                Box(Modifier.fillMaxWidth(if (tick >= 0) motor.progreso else 0f).height(8.dp).background(Color(nueva.color)))
            }
            Text("⭐ ${motor.nivel.estrellas.count { it.cogida }}/${motor.nivel.estrellas.size}", color = Color(0xFFFFE27A), fontWeight = FontWeight.Bold)
            Text("   Intento ${if (tick >= 0) motor.intentos else 0}", color = Color(0xCCFFFFFF), fontSize = 13.sp)
        }

        // Aviso temporal
        if (avisoTiempo > 0f) {
            Text(
                aviso, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp,
                modifier = Modifier.align(Alignment.Center).clip(RoundedCornerShape(12.dp)).background(Color(0xCCDC2626)).padding(horizontal = 16.dp, vertical = 10.dp)
            )
        }

        // Botones de forma
        Row(
            Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(bottom = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            for (f in formas) {
                val activa = motor.forma == f
                Box(
                    Modifier.size(58.dp).clip(RoundedCornerShape(16.dp))
                        .background(if (activa) Color(0xCCFFFFFF) else Color(0x66000000))
                        .border(if (f == nueva && formas.size > 1) 3.dp else 0.dp, Color(f.color), RoundedCornerShape(16.dp))
                        .clickable { if (!motor.cambiar(f)) formaRechazada = 1f },
                    contentAlignment = Alignment.Center
                ) { IconoForma(f, 38) }
            }
        }

        // Presentación de la forma nueva
        if (presentando) {
            Box(Modifier.fillMaxSize().background(Color(0xCC000000)).clickable { Progreso.marcarVista(ctx, nueva); presentando = false }, contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                    Text(if (d.mundo == 1) "¡Empieza la aventura!" else "¡Nueva forma!", color = Color(0xFFFFE27A), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    IconoForma(nueva, 110)
                    Text(nueva.nombre, color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Black)
                    Text(nueva.poder, color = Color.White, fontSize = 17.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp, start = 40.dp, end = 40.dp))
                    if (d.mundo > 1) Text("Cambia de forma con los botones de abajo. Las señales del camino te avisan de qué forma vas a necesitar.", color = Color(0xCCFFFFFF), fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 10.dp, start = 40.dp, end = 40.dp))
                    Text("Toca para empezar", color = Color(0xFFB8B8E8), fontSize = 15.sp, modifier = Modifier.padding(top = 18.dp))
                }
            }
        }

        // Nivel superado
        if (terminado) {
            val cogidas = motor.nivel.estrellas.count { it.cogida }
            val sig = if (d.num < Generador.NIVELES) DefNivel(d.mundo, d.num + 1) else if (d.mundo < Generador.MUNDOS) DefNivel(d.mundo + 1, 1) else null
            Box(Modifier.fillMaxSize().background(Color(0xCC000000)), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("¡Nivel ${d.nombre} superado!", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Black)
                    Text("⭐ $cogidas / ${motor.nivel.estrellas.size}    ·    Intentos: ${motor.intentos}", color = Color(0xFFFFE27A), fontSize = 18.sp, modifier = Modifier.padding(8.dp))
                    if (sig == null) Text("🏆 ¡Has completado todos los mundos!", color = Color.White, fontSize = 18.sp)
                    else if (sig.mundo != d.mundo) Text("Has desbloqueado el Mundo ${sig.mundo} y una forma nueva: ${Forma.values()[sig.mundo - 1].nombre}", color = Color.White, fontSize = 16.sp)
                    Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        BotonMenu("Mapa") { onSalir() }
                        BotonMenu("Repetir") { onSiguiente(d) }
                        if (sig != null) BotonMenu("Siguiente ▶", Color(nueva.color)) { onSiguiente(sig) }
                    }
                }
            }
        }
    }
}

@Composable
fun BotonMenu(texto: String, color: Color = Color(0x55FFFFFF), onClick: () -> Unit) {
    Box(Modifier.clip(RoundedCornerShape(16.dp)).background(color).clickable { onClick() }.padding(horizontal = 22.dp, vertical = 12.dp)) {
        Text(texto, color = if (color == Color(0x55FFFFFF)) Color.White else Color.Black, fontWeight = FontWeight.Bold, fontSize = 16.sp)
    }
}
