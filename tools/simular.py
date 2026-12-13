"""Simulador de Morfo: misma física que el juego. Un jugador automático busca (por anchura) una
secuencia de pulsaciones y cambios de forma que supere cada tramo. Si algún tramo es imposible, lo dice."""
import sys

H = 16
SUELO = 4  # el jugador corre sobre la fila 4
G = 120.0
SALTO = 33.0
SALTO_HEX = 27.0
CAIDA_MAX = 45.0
PLANEO = 3.0
DT = 1.0 / 120.0
DECISION = 4  # pasos de física por decisión (30 Hz)

TAM = {"Q": (1.8, 1.8), "O": (0.9, 0.9), "T": (1.8, 1.8), "R": (2.4, 0.9), "D": (1.8, 1.8), "H": (1.8, 1.8)}
FORMAS_MUNDO = ["Q", "O", "T", "R", "D", "H"]


def leer_tramos(ruta):
    tramos = []
    act = None
    for linea in open(ruta, encoding="utf-8"):
        l = linea.strip()
        if not l or l.startswith("#"):
            continue
        p = l.split()
        if p[0] == "@":
            act = {"nombre": p[1], "mundo": int(p[2]), "dif": int(p[3]), "ops": []}
            tramos.append(act)
        else:
            act["ops"].append(p)
    return tramos


class Nivel:
    """Rejilla: s = sólido, c = cristal, p = puerta, ^ = pinchos suelo, v = pinchos techo, b = botón (en el suelo)."""

    def __init__(self, ancho):
        self.ancho = ancho
        self.t = [[None] * H for _ in range(ancho)]
        for x in range(ancho):
            for y in range(SUELO):
                self.t[x][y] = "s"
        self.formas = {}  # x -> forma exigida
        self.estrellas = []

    def poner(self, x, y, v):
        if 0 <= x < self.ancho and 0 <= y < H:
            self.t[x][y] = v

    def aplicar(self, ops, base):
        for p in ops:
            o = p[0]
            a = [int(v) if v.lstrip("-").isdigit() else v for v in p[1:]]
            if o == "largo":
                continue
            x = base + a[0] if a and isinstance(a[0], int) else base
            if o == "hueco":
                for i in range(a[1]):
                    for y in range(SUELO):
                        self.poner(x + i, y, None)
            elif o == "pinchos":
                for i in range(a[1]):
                    self.poner(x + i, SUELO, "^")
            elif o == "pinchost":
                for i in range(a[1]):
                    self.poner(x + i, 11, "v")
            elif o == "bloque":
                for i in range(a[1]):
                    for y in range(SUELO, SUELO + a[2]):
                        self.poner(x + i, y, "s")
            elif o == "plataforma":
                for i in range(a[1]):
                    self.poner(x + i, a[2], "s")
            elif o == "tunel":
                for i in range(a[1]):
                    for y in range(SUELO + 1, H):
                        self.poner(x + i, y, "s")
            elif o == "cristal":
                for y in range(SUELO, H):
                    self.poner(x, y, "c")
            elif o == "techo":
                for i in range(a[1]):
                    for y in range(12, H):
                        self.poner(x + i, y, "s")
            elif o == "boton":
                for i in range(a[1]):
                    self.poner(x + i, SUELO - 1, "b")
            elif o == "puerta":
                for y in range(SUELO, H):
                    self.poner(x, y, "p")
            elif o == "forma":
                self.formas[x] = a[1]
            elif o == "estrella":
                self.estrellas.append((x, a[1]))


def construir(tramos_lista):
    ancho = 12 + sum(int(next(p[1] for p in t["ops"] if p[0] == "largo")) for t in tramos_lista) + 20
    n = Nivel(ancho)
    base = 12
    inicios = []
    for t in tramos_lista:
        n.aplicar(t["ops"], base)
        inicios.append(base)
        base += int(next(p[1] for p in t["ops"] if p[0] == "largo"))
    return n, inicios, base


def solido(n, cx, cy, puertas_abiertas):
    if cx < 0 or cx >= n.ancho:
        return False
    if cy < 0 or cy >= H:
        return False
    v = n.t[cx][cy]
    return v == "s" or v == "c" or v == "b" or (v == "p" and not puertas_abiertas)


def solapa(n, x, y, w, h, abiertas, rotos):
    """Devuelve 'muerte', 'cristal' (lista) o None/True si choca con sólido."""
    x0, x1 = int(x + 1e-6), int(x + w - 1e-6)
    y0, y1 = int(y + 1e-6) if y >= 0 else -1, int(y + h - 1e-6)
    cristales = []
    choque = False
    for cx in range(x0, x1 + 1):
        for cy in range(max(y0, 0), min(y1, H - 1) + 1):
            if cx < 0 or cx >= n.ancho:
                continue
            v = n.t[cx][cy]
            if v == "c" and (cx, cy) not in rotos:
                cristales.append((cx, cy))
            elif v == "s" or v == "b" or (v == "p" and not abiertas):
                choque = True
    return choque, cristales


def pinchado(n, x, y, w, h):
    for cx in range(int(x), int(x + w) + 1):
        for cy in range(max(int(y) - 1, 0), min(int(y + h) + 1, H)):
            if cx < 0 or cx >= n.ancho:
                continue
            v = n.t[cx][cy]
            if v == "^":
                bx0, bx1, by0, by1 = cx + 0.2, cx + 0.8, cy, cy + 0.7
            elif v == "v":
                bx0, bx1, by0, by1 = cx + 0.2, cx + 0.8, cy + 0.3, cy + 1
            else:
                continue
            if x < bx1 and x + w > bx0 and y < by1 and y + h > by0:
                return True
    return False


class Estado:
    __slots__ = ("x", "y", "vy", "forma", "grav", "suelo", "prev", "abiertas", "rotos", "vivo")

    def clave(self, paso):
        return (round(self.y * 4), round(self.vy / 3), self.forma, self.grav, self.suelo, self.prev, self.abiertas, len(self.rotos) > 0)

    def copia(self):
        e = Estado()
        for s in Estado.__slots__:
            setattr(e, s, getattr(self, s))
        e.rotos = set(self.rotos)
        return e


def en_suelo(n, e):
    w, h = TAM[e.forma]
    sonda = -0.02 if e.grav > 0 else 0.02
    ch, _ = solapa(n, e.x, e.y + sonda, w, h, e.abiertas, e.rotos)
    return ch


def cambiar(n, e, f):
    """Cambia de forma si cabe (apoyada en su suelo según la gravedad)."""
    if f == e.forma:
        return True
    w0, h0 = TAM[e.forma]
    w, h = TAM[f]
    ny = e.y if e.grav > 0 else e.y + h0 - h
    ch, cr = solapa(n, e.x, ny, w, h, e.abiertas, e.rotos)
    if ch or cr:
        return False
    e.forma, e.y = f, ny
    return True


def hay_techo(n, x0, x1, desde_y):
    for cx in range(int(x0), int(x1) + 1):
        if 0 <= cx < n.ancho:
            for cy in range(max(int(desde_y), 0), H):
                if n.t[cx][cy] in ("s", "c", "p"):
                    return True
    return False


def paso(n, e, v, pulsado):
    """Un paso de física. Devuelve False si muere."""
    w, h = TAM[e.forma]
    justo = pulsado and not e.prev
    if e.suelo:
        if e.forma in ("Q", "O", "T") and pulsado:
            e.vy = SALTO * e.grav; e.suelo = False
        elif e.forma == "H" and pulsado:
            e.vy = SALTO_HEX * e.grav; e.suelo = False
        elif e.forma == "R" and justo:
            e.vy = SALTO * e.grav; e.suelo = False
        elif e.forma == "D" and justo:
            if e.grav < 0 or hay_techo(n, e.x, e.x + w + 3, SUELO + 2):
                e.grav = -e.grav; e.suelo = False
    e.prev = pulsado
    # horizontal
    e.x += v * DT
    ch, cr = solapa(n, e.x, e.y, w, h, e.abiertas, e.rotos)
    if cr:
        if e.forma == "T":
            e.rotos.update(cr)
        else:
            return False
    if ch:
        return False
    # puerta de forma
    for gx, gf in n.formas.items():
        if e.x < gx + 1 and e.x + w > gx and gf != e.forma:
            return False
    # vertical
    e.vy -= G * e.grav * DT
    if abs(e.vy) > CAIDA_MAX:
        e.vy = CAIDA_MAX if e.vy > 0 else -CAIDA_MAX
    if e.forma == "R" and pulsado and e.vy * e.grav < -PLANEO:
        e.vy = -PLANEO * e.grav
    e.y += e.vy * DT
    ch, cr = solapa(n, e.x, e.y, w, h, e.abiertas, e.rotos)
    if cr and e.forma == "T":
        e.rotos.update(cr); cr = []
    if ch or cr:
        hacia_suelo = (e.vy * e.grav) < 0
        if e.vy < 0:
            e.y = int(e.y + 1e-6) + 1.0  # apoyar encima de la casilla
        else:
            e.y = int(e.y + h - 1e-6) - h  # pegar debajo
        ch2, cr2 = solapa(n, e.x, e.y, w, h, e.abiertas, e.rotos)
        if ch2 or cr2:
            return False
        e.vy = 0.0
        e.suelo = hacia_suelo
    else:
        e.suelo = en_suelo(n, e)
    # sin techo encima con la gravedad invertida: vuelve a la normal
    if e.grav < 0 and not hay_techo(n, e.x, e.x + w, e.y + h - 0.01):
        e.grav = 1; e.suelo = False
    # botón: el hexágono lo hunde con su peso
    if e.forma == "H" and e.suelo and e.grav > 0:
        for cx in range(int(e.x), int(e.x + w) + 1):
            if 0 <= cx < n.ancho and n.t[cx][SUELO - 1] == "b":
                e.abiertas = True
    if pinchado(n, e.x, e.y, w, h):
        return False
    if e.y < -3 or e.y > H + 3:
        return False
    return True


def resolver(n, x0, x1, v, formas, max_estados=120):
    e = Estado()
    e.x, e.y, e.vy, e.forma, e.grav, e.suelo, e.prev, e.abiertas, e.vivo = x0, float(SUELO), 0.0, "Q", 1, True, False, False, True
    e.rotos = set()
    frontera = [e]
    paso_n = 0
    while frontera:
        nuevos = {}
        for s in frontera:
            for f in formas:
                for pul in (False, True):
                    c = s.copia()
                    if not cambiar(n, c, f):
                        continue
                    ok = True
                    for _ in range(DECISION):
                        if not paso(n, c, v, pul):
                            ok = False; break
                    if not ok:
                        continue
                    if c.x >= x1 and c.grav > 0 and c.suelo:
                        return True
                    k = c.clave(paso_n)
                    if k not in nuevos:
                        nuevos[k] = c
        # Reparte la memoria entre formas y gravedades para no perder caminos de las formas nuevas
        cubos = {}
        for c in nuevos.values():
            cubos.setdefault((c.forma, c.grav), []).append(c)
        frontera = []
        for lista in cubos.values():
            frontera.extend(lista[:max_estados])
        paso_n += 1
        if paso_n > 2000:
            return False
    return False


if __name__ == "__main__":
    tramos = leer_tramos(sys.argv[1])
    velocidades = [13.0, 17.5]
    solo = sys.argv[2] if len(sys.argv) > 2 else None
    fallos = 0
    for t in tramos:
        if solo and not t["nombre"].startswith(solo):
            continue
        formas = FORMAS_MUNDO[: t["mundo"]]
        for v in velocidades:
            n, inicios, fin = construir([t])
            ok = resolver(n, 12 - 2, fin + 2, v, formas)
            if not ok:
                fallos += 1
            print(f"{'OK ' if ok else 'IMPOSIBLE'}  {t['nombre']:22s} v={v}", flush=True)
    print("Fallos:", fallos)
