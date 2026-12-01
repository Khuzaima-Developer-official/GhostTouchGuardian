package com.ghosttouch.guardian

import org.junit.Assert.*
import org.junit.Test

class BackwardCompatibilityTest {

    @Test fun `v4_prefs_keys_unchanged`() {
        assertEquals("en",  K.PK_EN)
        assertEquals("pen", K.PK_PEN)
        assertEquals("blk", K.PK_BLK)
        assertEquals("zns", K.PK_ZNS)
        assertEquals("sts", K.PK_STS)
        assertEquals("ajG", K.PK_AJG)
        assertEquals("ajH", K.PK_AJH)
    }

    @Test fun `v4_safe_zone_has_check_preserved`() {
        val zone = Z(10f, 20f, 100f, 200f)
        assertTrue(zone.has(50f, 100f))
        assertFalse(zone.has(5f, 100f))
        // 221f is the first point clearly outside the zone (y range is 20..220 inclusive)
        assertFalse(zone.has(50f, 221f))
    }

    @Test fun `v4_safe_zone_json_round_trips`() {
        val zones = listOf(Z(0f, 0f, 500f, 500f), Z(100f, 200f, 300f, 400f))
        val restored = ZStore.fromJson(ZStore.toJson(zones))
        assertEquals(2, restored.size)
        assertEquals(zones[0], restored[0])
        assertEquals(zones[1], restored[1])
    }

    @Test fun `v4_vrd_data_class_preserved`() {
        val v = Vrd(ghost=true, h=0, g=5, j=1.5f, why="Burst:30ms")
        assertTrue(v.ghost); assertEquals(0, v.h); assertEquals(5, v.g)
    }

    @Test fun `v4_service_actions_preserved`() {
        assertEquals("gtg.START",  K.A_START)
        assertEquals("gtg.STOP",   K.A_STOP)
        assertEquals("gtg.TOGGLE", K.A_TOGGLE)
        assertEquals("gtg.PEN",    K.A_PEN)
        assertEquals("gtg.STATS",  K.A_STATS)
        assertEquals("gtg.WRONG",  K.A_WRONG)
    }

    @Test fun `v4_detection_thresholds_unchanged`() {
        assertEquals(50L,    K.BI)
        assertEquals(55f,    K.BD)
        assertEquals(50L,    K.E0)
        assertEquals(500L,   K.E1)
        assertEquals(0.016f, K.AT)
        assertEquals(0.030f, K.SH)
        assertEquals(0.07f,  K.PH)
    }

    @Test fun `v5_new_pref_keys_no_collision_with_v4`() {
        val v4Keys = setOf(K.PK_EN, K.PK_PEN, K.PK_BLK, K.PK_ZNS,
                           K.PK_STS, K.PK_AJG, K.PK_AJH, K.PK_MIG)
        val v5Keys = setOf(K.PK_MODE, K.PK_GHOST_ID,
                           K.PK_SPAM_ENABLED, K.PK_PHASE2_ENABLED, K.PK_TUTORIAL)
        assertTrue("Key collision: ${v4Keys.intersect(v5Keys)}",
            v4Keys.intersect(v5Keys).isEmpty())
    }
}
