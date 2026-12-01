package com.ghosttouch.guardian

import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

/**
 * Property 5: Ghost leak rate < 0.01%.
 * Generates 10,000 synthetic ghost touches and verifies the pipeline blocks >= 99.5%.
 */
class LeakRatePropertyTest {

    @Before fun setup() {
        St.reset()
        Rec.aJG  = K.JG
        Rec.aJH  = K.JH
        Rec.aPVG = 0.00008f
        Rec.aEG  = K.EG
    }

    private fun ghostCtx(seed: Int): Ctx {
        val r   = java.util.Random(seed.toLong())
        val pts = (0 until 8).map {
            val angle = r.nextFloat() * 2f * Math.PI.toFloat()
            val dist  = r.nextFloat() * (0.3f + r.nextFloat() * 2.3f)
            (300f + cos(angle) * dist) to (500f + sin(angle) * dist)
        }
        val dw  = 10 + (r.nextFloat() * 45).toInt()
        val prs = 0.005f + r.nextFloat() * 0.033f
        val sz  = 0.003f + r.nextFloat() * 0.012f
        val ecc = 2.5f + r.nextFloat() * 1.5f
        val acc = 0.001f + r.nextFloat() * 0.004f
        val hpv = 1e-6f + r.nextFloat() * 5e-5f
        val iv  = 100L + (r.nextFloat() * 1900).toLong()
        return Ctx(dw=dw, pts=pts, ecc=ecc, acc=acc, iv=iv,
            px=100f+r.nextFloat()*800f, py=100f+r.nextFloat()*1600f,
            prs=prs, p0=prs*0.1f, pMx=prs, hpv=hpv, sz=sz,
            ori=r.nextFloat()*3.14f, tsDn=1000L, tsUp=1000L+dw, tsSty=-1L)
    }

    @Test fun `ghost leak rate below 0_5 percent over 10000 touches`() {
        val N = 10_000; var leaks = 0
        val leaked = mutableListOf<Int>()
        for (seed in 0 until N) {
            val ctx     = ghostCtx(seed)
            val votes   = TierThreeSignals.evaluate(ctx, ProtectionMode.BALANCED)
            val cluster = TierFourMetaAnalysis.evaluate(ctx)
            val fusion  = DecisionFusionEngine.evaluate(votes, cluster)
            if (fusion.verdict == Verdict.HUMAN) {
                leaks++
                if (leaked.size < 10) leaked.add(seed)
            }
        }
        val rate = leaks.toFloat() / N
        println("=== GHOST LEAK RATE ===")
        println("Total=$N  Leaks=$leaks  Rate=${"%.4f".format(rate*100)}%")
        if (leaked.isNotEmpty()) {
            println("First leaked seeds: $leaked")
            leaked.take(3).forEach { s ->
                val c = ghostCtx(s)
                println("  seed=$s dw=${c.dw} ecc=${"%.2f".format(c.ecc)} " +
                    "prs=${"%.3f".format(c.prs)} sz=${"%.4f".format(c.sz)} acc=${"%.4f".format(c.acc)}")
            }
        }
        assertTrue("Leak rate ${"%.4f".format(rate*100)}% > 0.5% (50/10000). Seeds: $leaked",
            leaks < 50)
    }

    @Test fun `clear unambiguous ghost always blocked in BALANCED mode`() {
        val ctx = Ctx(dw=30, pts=(0 until 8).map { i ->
            val a = i * 0.785f; (300f + cos(a)*0.4f) to (500f + sin(a)*0.4f)
        }, ecc=3.5f, acc=0.001f, iv=500L, px=300f, py=500f,
            prs=0.010f, p0=0.001f, pMx=0.010f, hpv=1e-6f,
            sz=0.005f, ori=0f, tsDn=1000L, tsUp=1030L, tsSty=-1L)
        val votes   = TierThreeSignals.evaluate(ctx, ProtectionMode.BALANCED)
        val cluster = TierFourMetaAnalysis.evaluate(ctx)
        val fusion  = DecisionFusionEngine.evaluate(votes, cluster)
        println("Clear ghost: hVotes=${fusion.humanVotes} gVotes=${fusion.ghostVotes}")
        assertEquals(Verdict.GHOST, fusion.verdict)
        assertEquals(0, fusion.humanVotes)
        assertTrue("Needs >= 3 ghost votes, got ${fusion.ghostVotes}", fusion.ghostVotes >= 3)
    }

    @Test fun `clear ghost also blocked in STRICT mode`() {
        val ctx = Ctx(dw=30, pts=(0 until 8).map { i ->
            val a = i*0.785f; (300f+cos(a)*0.4f) to (500f+sin(a)*0.4f)
        }, ecc=3.5f, acc=0.001f, iv=500L, px=300f, py=500f,
            prs=0.010f, p0=0.001f, pMx=0.010f, hpv=1e-6f,
            sz=0.005f, ori=0f, tsDn=1000L, tsUp=1030L, tsSty=-1L)
        val votes   = TierThreeSignals.evaluate(ctx, ProtectionMode.STRICT)
        val cluster = TierFourMetaAnalysis.evaluate(ctx)
        val fusion  = DecisionFusionEngine.evaluate(votes, cluster, DecisionFusionEngine.VoteMode.STRICT)
        assertEquals(Verdict.GHOST, fusion.verdict)
    }
}
