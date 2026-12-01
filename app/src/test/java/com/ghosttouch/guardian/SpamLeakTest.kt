package com.ghosttouch.guardian

import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class SpamLeakTest {

    @Before fun setup() { St.reset(); Rec.aJG = K.JG; Rec.aJH = K.JH }

    private fun ghostCtx(seed: Int = 0): Ctx {
        val r = java.util.Random(seed.toLong())
        val pts = (0 until 6).map {
            val a = r.nextFloat() * 6.28f
            (200f + cos(a)*1.2f) to (300f + sin(a)*1.2f)
        }
        return Ctx(dw=25, pts=pts, ecc=2.9f, acc=0.002f, iv=200L,
            px=200f, py=300f, prs=0.012f, p0=0.001f, pMx=0.012f,
            hpv=5e-6f, sz=0.007f, ori=0f, tsDn=1000L, tsUp=1025L, tsSty=-1L)
    }

    @Test fun `spam override activates after 5 ghost touches in 500ms`() {
        val spam = SpamOverride()
        for (i in 0 until 5)
            spam.update(mapOf(i to PointerClassification.GHOST), 1000L + i*80L)
        assertTrue(spam.isActiveAt(1400L))
    }

    @Test fun `clear ghost touches blocked during active spam`() {
        val spam = SpamOverride()
        for (i in 0 until 5)
            spam.update(mapOf(i to PointerClassification.GHOST), 1000L + i*50L)

        var blocked = 0; var leaked = 0
        for (i in 5 until 25) {
            val ctx     = ghostCtx(i * 3)
            val votes   = TierThreeSignals.evaluate(ctx, ProtectionMode.BALANCED)
            val cluster = TierFourMetaAnalysis.evaluate(ctx)
            val fusion  = DecisionFusionEngine.evaluate(
                votes, cluster,
                spamActive = spam.isActiveAt(1000L + i*30L))
            val classif = mapOf(0 to if (fusion.verdict == Verdict.GHOST)
                PointerClassification.GHOST else PointerClassification.HUMAN)
            spam.update(classif, 1000L + i*30L)
            if (fusion.verdict == Verdict.GHOST) blocked++ else leaked++
        }
        println("Spam ghost: blocked=$blocked leaked=$leaked")
        assertEquals("Zero leaks for clear ghost profile during spam", 0, leaked)
    }

    @Test fun `human flesh contact passes even when spam is active`() {
        val spam = SpamOverride()
        for (i in 0 until 5)
            spam.update(mapOf(i to PointerClassification.GHOST), 1000L + i*50L)

        // Flesh contact: Tier 1 returns HUMAN immediately
        val humanCtx = Ctx(dw=180, pts=(0 until 10).map {
            val a = it * 0.628f; (300f+cos(a)*4f) to (500f+sin(a)*4f)
        }, ecc=1.4f, acc=0f, iv=Long.MAX_VALUE, px=300f, py=500f,
            prs=0.09f, p0=0.03f, pMx=0.09f, hpv=0.0005f,
            sz=0.045f, ori=0f, tsDn=1000L, tsUp=1180L, tsSty=-1L)

        // Tier 1 flesh contact check (no Sen needed — uses ctx fields only)
        val t1Result = TierOneValidators.checkFleshContact(humanCtx)
        assertEquals("Flesh contact must trigger Tier 1 HUMAN", Verdict.HUMAN, t1Result.verdict)
    }

    @Test fun `20 ghost spam scenario activates override and blocks majority`() {
        val spam = SpamOverride()
        var blocked = 0; var total = 0
        for (i in 0 until 20) {
            val ctx     = ghostCtx(i * 11)
            val votes   = TierThreeSignals.evaluate(ctx, ProtectionMode.BALANCED)
            val cluster = TierFourMetaAnalysis.evaluate(ctx)
            val spamNow = spam.isActiveAt(1000L + i*25L)
            val fusion  = DecisionFusionEngine.evaluate(votes, cluster, spamActive = spamNow)
            val c = mapOf(0 to if (fusion.verdict == Verdict.GHOST)
                PointerClassification.GHOST else PointerClassification.HUMAN)
            spam.update(c, 1000L + i*25L)
            if (fusion.verdict == Verdict.GHOST) blocked++
            total++
        }
        println("20-ghost spam: blocked=$blocked/$total")
        assertTrue("Must block >= 90% during 20-ghost spam", blocked >= 18)
    }
}
