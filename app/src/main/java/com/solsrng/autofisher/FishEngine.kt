package com.solsrng.autofisher

import android.content.Context
import android.graphics.Rect
import android.os.Handler
import android.os.SystemClock
import kotlin.math.abs
import kotlin.math.max

/** Resultado da calibração: onde fica a janela da pesca e quanto ela muda a tela. */
class Calib(
    val gw: Int,
    val gh: Int,
    val region: BooleanArray,
    val noise: IntArray,
    val peak: Float,
    val idle: Float
)

object CalibStore {
    private fun prefs(c: Context) = c.getSharedPreferences("calib", Context.MODE_PRIVATE)

    fun save(c: Context, k: Calib) {
        prefs(c).edit()
            .putInt("gw", k.gw).putInt("gh", k.gh)
            .putFloat("peak", k.peak).putFloat("idle", k.idle)
            .putString("region", k.region.joinToString("") { if (it) "1" else "0" })
            .putString("noise", k.noise.joinToString(","))
            .apply()
    }

    fun load(c: Context): Calib? {
        val p = prefs(c)
        val gw = p.getInt("gw", 0)
        val gh = p.getInt("gh", 0)
        val rs = p.getString("region", null) ?: return null
        val ns = p.getString("noise", null) ?: return null
        if (gw == 0 || gh == 0 || rs.length != gw * gh) return null
        val noise = try {
            ns.split(",").map { it.toInt() }.toIntArray()
        } catch (e: Exception) {
            return null
        }
        if (noise.size != gw * gh) return null
        return Calib(gw, gh, BooleanArray(rs.length) { rs[it] == '1' }, noise, p.getFloat("peak", 0.5f), p.getFloat("idle", 0f))
    }

    fun clear(c: Context) { prefs(c).edit().clear().apply() }

    fun summary(c: Context): String {
        val k = load(c) ?: return "Não calibrado"
        return "Calibrado • ${k.region.count { it }} células • pico ${(k.peak * 100).toInt()}% • ruído ${(k.idle * 100).toInt()}%"
    }
}

/**
 * Calibra e pesca lendo a tela.
 * Ideia: guarda como a tela fica parada (referência), lança a vara uma vez e vê quais áreas mudam
 * (janela do minigame/resultado). Na pesca, mede quanto essa área mudou: mudou muito = pescando.
 */
class FishEngine(
    private val ctx: Context,
    private val handler: Handler,
    private val maskRect: () -> Rect?
) {
    private var gen = 0

    fun cancel() { gen++ }

    private fun mask(gw: Int, gh: Int): BooleanArray {
        val m = BooleanArray(gw * gh)
        val r = maskRect() ?: return m
        val sz = Macro.realSize(ctx)
        val x0 = (r.left * gw / sz[0]).coerceIn(0, gw - 1)
        val x1 = ((r.right * gw + sz[0] - 1) / sz[0]).coerceIn(0, gw - 1)
        val y0 = (r.top * gh / sz[1]).coerceIn(0, gh - 1)
        val y1 = ((r.bottom * gh + sz[1] - 1) / sz[1]).coerceIn(0, gh - 1)
        for (y in y0..y1) for (x in x0..x1) m[y * gw + x] = true
        return m
    }

    private fun changed(v: Int, b: Int, noise: Int) = abs(v - b) > max(26, noise * 2 + 10)

    private fun mean(frames: List<ScreenGrabber.Frame>): IntArray {
        val n = frames[0].grid.size
        return IntArray(n) { i -> frames.sumOf { it.grid[i] } / frames.size }
    }

    private fun activity(f: ScreenGrabber.Frame, base: IntArray, cal: Calib, mask: BooleanArray): Float {
        var n = 0
        var c = 0
        for (i in f.grid.indices) {
            if (!cal.region[i] || mask[i]) continue
            n++
            if (changed(f.grid[i], base[i], cal.noise[i])) c++
        }
        return if (n < 6) 0f else c.toFloat() / n
    }

    /** Detecta a cor do botão no ponto Fish: azul = Fish; vermelho = Exit. */
    private fun fishButtonVisible(f: ScreenGrabber.Frame): Boolean {
        if (f.colorGrid.isEmpty()) return false
        val gw = f.gw
        val gh = f.gh
        val cx = (Macro.fishX(ctx) * gw).toInt().coerceIn(0, gw - 1)
        val cy = (Macro.fishY(ctx) * gh).toInt().coerceIn(0, gh - 1)
        val rx = max(2, (gw * 0.065f).toInt())
        val ry = max(1, (gh * 0.035f).toInt())
        var blue = 0
        var red = 0
        for (y in (cy - ry).coerceAtLeast(0)..(cy + ry).coerceAtMost(gh - 1)) {
            for (x in (cx - rx).coerceAtLeast(0)..(cx + rx).coerceAtMost(gw - 1)) {
                val c = f.colorGrid[y * gw + x]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                if (b > r * 1.18f && b > g * 1.04f && b > 65) blue++
                if (r > b * 1.18f && r > g * 1.02f && r > 65) red++
            }
        }
        return blue >= 2 && blue > red
    }

    /**
     * Localiza a faixa móvel do minigame. Não depende de azul: procura uma faixa
     * colorida/mais clara dentro do trilho superior, pois a cor pode mudar.
     * Coordenadas relativas baseadas na tela de pesca enviada pelo usuário.
     */
    private fun movingTargetBand(f: ScreenGrabber.Frame): Pair<Float, Float>? {
        if (f.colorGrid.isEmpty()) return null
        val x0 = (f.gw * 0.35f).toInt().coerceIn(0, f.gw - 1)
        val x1 = (f.gw * 0.65f).toInt().coerceIn(x0 + 1, f.gw - 1)
        val cy = (f.gh * 0.645f).toInt().coerceIn(1, f.gh - 2)
        val active = BooleanArray(f.gw)
        for (x in x0..x1) {
            var score = 0
            for (y in (cy - 1)..(cy + 1)) {
                val c = f.colorGrid[y * f.gw + x]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                val hi = max(r, max(g, b))
                val lo = minOf(r, minOf(g, b))
                // Cor saturada (qualquer matiz) ou faixa clara; ignora o fundo escuro.
                if (hi > 72 && (hi - lo > 22 || hi > 155)) score++
            }
            active[x] = score >= 2
        }
        var bestStart = -1
        var bestEnd = -1
        var x = x0
        while (x <= x1) {
            if (!active[x]) { x++; continue }
            val start = x
            while (x <= x1 && active[x]) x++
            val end = x - 1
            val width = end - start + 1
            // Evita bordas e textos: o alvo costuma ocupar uma parte curta do trilho.
            if (width in 3..(f.gw / 5) && width > bestEnd - bestStart) {
                bestStart = start
                bestEnd = end
            }
        }
        if (bestStart < 0) return null
        return Pair(bestStart.toFloat() / f.gw, (bestEnd + 1).toFloat() / f.gw)
    }

    /** Detecta a linha vermelha móvel no trilho inferior. */
    private fun movingReelMarker(f: ScreenGrabber.Frame): Float? {
        if (f.colorGrid.isEmpty()) return null
        val x0 = (f.gw * 0.35f).toInt().coerceIn(0, f.gw - 1)
        val x1 = (f.gw * 0.65f).toInt().coerceIn(x0 + 1, f.gw - 1)
        val cy = (f.gh * 0.712f).toInt().coerceIn(2, f.gh - 3)
        var bestX = -1
        var bestScore = 0
        for (x in x0..x1) {
            var score = 0
            for (y in (cy - 2)..(cy + 2)) {
                val c = f.colorGrid[y * f.gw + x]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                if (r > 115 && r > g * 1.35f && r > b * 1.35f) score++
            }
            if (score > bestScore) { bestScore = score; bestX = x }
        }
        return if (bestScore >= 2 && bestX >= 0) bestX.toFloat() / f.gw else null
    }

    // ------------------------------------------------------------------
    //  Calibração automática
    // ------------------------------------------------------------------
    fun calibrate(log: (String) -> Unit, done: (Boolean) -> Unit) {
        val myGen = ++gen
        val svc = TapAccessibilityService.instance
        if (svc == null) { log("Ative a acessibilidade antes de calibrar"); done(false); return }
        if (!ScreenGrabber.active) { log("Ligue a captura de tela no app antes de calibrar"); done(false); return }
        val sz = Macro.realSize(ctx)
        val idleFrames = ArrayList<ScreenGrabber.Frame>()
        val obsFrames = ArrayList<ScreenGrabber.Frame>()
        var phase = 0
        var phaseStart = SystemClock.uptimeMillis()
        var misses = 0
        var lastReel = 0L
        var base: IntArray? = null
        var noise: IntArray? = null
        log("Calibrando: mantenha a tela do jogo parada por 3 segundos...")

        fun finish() {
            val b = base
            val nz = noise
            if (b == null || nz == null) { done(false); return }
            val gw = idleFrames[0].gw
            val gh = idleFrames[0].gh
            val n = gw * gh
            if ((idleFrames + obsFrames).any { it.gw != gw || it.gh != gh }) {
                log("A tela girou durante a calibração. Tente de novo.")
                done(false); return
            }
            val mk = mask(gw, gh)
            val cnt = IntArray(n)
            for (f in obsFrames) {
                for (i in 0 until n) {
                    if (!mk[i] && changed(f.grid[i], b[i], nz[i])) cnt[i]++
                }
            }
            val need = max(3, (obsFrames.size * 0.06f).toInt())
            val raw = BooleanArray(n) { cnt[it] >= need }
            val region = BooleanArray(n)
            for (y in 0 until gh) {
                for (x in 0 until gw) {
                    val i = y * gw + x
                    if (!raw[i]) continue
                    var nb = 0
                    for (dy in -1..1) for (dx in -1..1) {
                        if (dx == 0 && dy == 0) continue
                        val xx = x + dx
                        val yy = y + dy
                        if (xx in 0 until gw && yy in 0 until gh && raw[yy * gw + xx]) nb++
                    }
                    region[i] = nb >= 2
                }
            }
            val size = region.count { it }
            if (size < 8) {
                log("Pouca mudança na tela ($size células). Confira o botão Pescar e deixe a janela flutuante fora da área.")
                done(false); return
            }
            fun act(f: ScreenGrabber.Frame): Float {
                var c = 0
                for (i in 0 until n) if (region[i] && changed(f.grid[i], b[i], nz[i])) c++
                return c.toFloat() / size
            }
            val peak = obsFrames.maxOf { act(it) }
            val idle = idleFrames.maxOf { act(it) }
            if (peak < idle * 2 + 0.1f) {
                log("Não consegui separar parado de pescando (pico ${(peak * 100).toInt()}%, ruído ${(idle * 100).toInt()}%).")
                done(false); return
            }
            CalibStore.save(ctx, Calib(gw, gh, region, nz, peak, idle))
            log("Calibrado: $size células, pico ${(peak * 100).toInt()}%, ruído ${(idle * 100).toInt()}%")
            done(true)
        }

        val tick = object : Runnable {
            override fun run() {
                if (myGen != gen) return
                val now = SystemClock.uptimeMillis()
                val f = ScreenGrabber.fresh()
                if (f == null) {
                    misses++
                    if (misses > 12) { log("Sem imagem da tela. Religue a captura."); done(false); return }
                    handler.postDelayed(this, 250)
                    return
                }
                if (phase == 0) {
                    idleFrames.add(f)
                    if (now - phaseStart >= 3000 && idleFrames.size >= 6) {
                        val b = mean(idleFrames)
                        base = b
                        noise = IntArray(b.size) { i -> idleFrames.maxOf { abs(it.grid[i] - b[i]) } }
                        phase = 1
                        phaseStart = now
                        lastReel = now
                        log("Lançando a vara e observando a tela por 14 segundos...")
                        svc.perform(Step('T', Macro.fishX(ctx), Macro.fishY(ctx)), sz[0], sz[1], null)
                    }
                } else {
                    obsFrames.add(f)
                    if (Macro.hasReelPos(ctx) &&
                        (kotlin.math.abs(Macro.reelX(ctx) - Macro.fishX(ctx)) > 0.04f ||
                         kotlin.math.abs(Macro.reelY(ctx) - Macro.fishY(ctx)) > 0.04f) &&
                        now - lastReel >= Macro.intervalMs(ctx)) {
                        lastReel = now
                        svc.perform(Step('T', Macro.reelX(ctx), Macro.reelY(ctx)), sz[0], sz[1], null)
                    }
                    if (now - phaseStart >= 14000) { finish(); return }
                }
                handler.postDelayed(this, 250)
            }
        }
        handler.post(tick)
    }

    // ------------------------------------------------------------------
    //  Pesca lendo a tela
    // ------------------------------------------------------------------
    /**
     * [capMs] > 0 limita o tempo pescando (depois chama onSell("tempo")).
     * Chama onSell("cheio") quando pescar não tem resposta várias vezes, e onSell("erro") se algo parar.
     */
    fun fish(
        alive: () -> Boolean,
        capMs: Long,
        log: (String) -> Unit,
        status: (String) -> Unit,
        onSell: (String) -> Unit
    ) {
        val myGen = ++gen
        val cal = CalibStore.load(ctx)
        val vision = cal != null && ScreenGrabber.active
        log(if (vision) "Pesca lendo a tela" else "Sem calibração ou captura: pescando por intervalo")
        val sz = Macro.realSize(ctx)
        val t0 = SystemClock.uptimeMillis()
        val interval = Macro.intervalMs(ctx)
        val sens = Macro.sensitivity(ctx)
        val maxBusy = Macro.maxBusySec(ctx) * 1000L
        var base: IntArray? = null
        val baseFrames = ArrayList<ScreenGrabber.Frame>()
        var busy = false
        var busyC = 0
        var idleC = 0
        var lastCast = 0L
        var lastReel = 0L
        var busySince = 0L
        var casts = 0
        var lastBase = t0
        var fishCount = 0
        var warned = false
        var awaitingFishCycle = false
        var sawExitAfterCast = false
        var fishTapAt = 0L

        fun tapFish(f: ScreenGrabber.Frame): Boolean {
            if (!fishButtonVisible(f)) return false
            TapAccessibilityService.instance?.perform(Step('T', Macro.fishX(ctx), Macro.fishY(ctx)), sz[0], sz[1], null)
            return true
        }
        var lastAutoReelTap = 0L
        fun tapAtTarget() {
            // O jogo aceita toque em qualquer ponto; o padrão fica no painel da pesca,
            // separado do botão Fish/Exit. O usuário pode definir outro ponto em REELPOS.
            val tx = if (Macro.hasReelPos(ctx)) Macro.reelX(ctx) else 0.50f
            val ty = if (Macro.hasReelPos(ctx)) Macro.reelY(ctx) else 0.72f
            TapAccessibilityService.instance?.perform(Step('T', tx, ty), sz[0], sz[1], null)
        }

        val tick = object : Runnable {
            override fun run() {
                if (myGen != gen || !alive()) return
                val now = SystemClock.uptimeMillis()
                if (capMs > 0 && now - t0 >= capMs) { onSell("tempo"); return }
                if (TapAccessibilityService.instance == null) {
                    log("Acessibilidade desligada")
                    onSell("erro"); return
                }
                if (!vision || cal == null) {
                    status("SEM CALIBRAÇÃO: ative a leitura visual")
                    handler.postDelayed(this, 1000)
                    return
                }
                val f = ScreenGrabber.fresh()
                if (f == null || f.gw != cal.gw || f.gh != cal.gh) {
                    if (!warned) { log("Sem imagem compatível da tela. Pescando por intervalo."); warned = true }
                    status("SEM IMAGEM: aguardando captura")
                    handler.postDelayed(this, 1000)
                    return
                }
                val cur = base
                if (cur == null) {
                    baseFrames.add(f)
                    status("LENDO A TELA...")
                    if (baseFrames.size >= 5) {
                        base = mean(baseFrames)
                        lastBase = now
                        log("Referência da tela capturada")
                    }
                    handler.postDelayed(this, 250)
                    return
                }
                val fishVisible = fishButtonVisible(f)
                if (awaitingFishCycle) {
                    if (!fishVisible) sawExitAfterCast = true
                    if (sawExitAfterCast && fishVisible) {
                        awaitingFishCycle = false
                        sawExitAfterCast = false
                        log("Botão Fish voltou; próxima pesca liberada")
                    } else if (!sawExitAfterCast && now - fishTapAt > 8000L) {
                        // Se o toque não mudou a tela, permite tentar novamente no botão azul.
                        awaitingFishCycle = false
                        log("O botão Fish não mudou; nova tentativa liberada")
                    }
                }
                val a = activity(f, cur, cal, mask(cal.gw, cal.gh))
                val thr = max(max(0.08f, cal.peak * sens / 100f), cal.idle * 2 + 0.05f)
                val isBusy = if (busy) a >= thr * 0.6f else a >= thr
                if (isBusy) { busyC++; idleC = 0 } else { idleC++; busyC = 0 }
                if (!busy && busyC >= 2) {
                    busy = true; busySince = now; casts = 0
                    log("Pesca em andamento")
                } else if (busy && idleC >= 3) {
                    busy = false; fishCount++; lastCast = 0L
                    log("Pesca concluída (#$fishCount)")
                }
                status((if (busy) "PESCANDO" else "AGUARDANDO") + " • tela ${(a * 100).toInt()}%")
                if (busy) {
                    val target = movingTargetBand(f)
                    val marker = movingReelMarker(f)
                    if (target != null && marker != null) {
                        val margin = 0.008f
                        val aligned = marker >= target.first - margin && marker <= target.second + margin
                        if (aligned && now - lastAutoReelTap >= maxOf(280L, interval / 2L)) {
                            tapAtTarget()
                            lastAutoReelTap = now
                            lastReel = now
                            status("MINIGAME: faixa alinhada • toque automático")
                        } else if (!aligned) {
                            status("MINIGAME: acompanhando faixa móvel")
                        }
                    } else {
                        status("MINIGAME: detectando faixas… mantenha a captura ligada")
                    }
                    if (now - busySince > maxBusy) {
                        log("Aguardando o botão Fish voltar; nenhum toque de cancelamento será enviado")
                        busySince = now
                    }
                } else {
                    if (!fishVisible || awaitingFishCycle) status("AGUARDANDO BOTÃO FISH (Exit bloqueado)")
                    if (!awaitingFishCycle && now - lastCast >= 1000L && fishVisible) {
                        if (casts >= 5) {
                            log("Sem resposta ao pescar $casts vezes: inventário cheio?")
                            onSell("cheio"); return
                        }
                        if (tapFish(f)) {
                            lastCast = now
                            casts++
                            awaitingFishCycle = true
                            sawExitAfterCast = false
                            fishTapAt = now
                            log("Botão Fish azul detectado; toque enviado uma vez")
                        }
                    }
                    if (idleC >= 6 && now - lastBase > 45000L) {
                        base = f.grid.copyOf()
                        lastBase = now
                    }
                }
                handler.postDelayed(this, 200)
            }
        }
        handler.post(tick)
    }
}
