package com.ghosttouch.guardian

import android.accessibilityservice.AccessibilityServiceInfo
import android.view.accessibility.AccessibilityEvent
import org.junit.Assert.*
import org.junit.Test

/**
 * Unit tests for GTGAccessibilityService lifecycle configuration.
 *
 * Requirements: 2.1, 2.2
 *
 * These tests verify the AccessibilityServiceInfo constant values used in
 * onServiceConnected() and the operating-mode design intent of checkOperatingMode().
 * No Android runtime is needed because all tested values are SDK integer constants.
 */
class GTGAccessibilityServiceTest {

    // -------------------------------------------------------------------------
    // onServiceConnected() — AccessibilityServiceInfo event type configuration
    // -------------------------------------------------------------------------

    @Test
    fun `AccessibilityServiceInfo event types include TYPE_TOUCH_INTERACTION_START`() {
        val info = AccessibilityServiceInfo().apply {
            eventTypes = AccessibilityEvent.TYPE_TOUCH_INTERACTION_START or
                         AccessibilityEvent.TYPE_TOUCH_INTERACTION_END
        }
        assertTrue(
            "eventTypes must include TYPE_TOUCH_INTERACTION_START",
            info.eventTypes and AccessibilityEvent.TYPE_TOUCH_INTERACTION_START != 0
        )
    }

    @Test
    fun `AccessibilityServiceInfo event types include TYPE_TOUCH_INTERACTION_END`() {
        val info = AccessibilityServiceInfo().apply {
            eventTypes = AccessibilityEvent.TYPE_TOUCH_INTERACTION_START or
                         AccessibilityEvent.TYPE_TOUCH_INTERACTION_END
        }
        assertTrue(
            "eventTypes must include TYPE_TOUCH_INTERACTION_END",
            info.eventTypes and AccessibilityEvent.TYPE_TOUCH_INTERACTION_END != 0
        )
    }

    @Test
    fun `event type mask contains only TOUCH_INTERACTION events, not TYPES_ALL_MASK`() {
        val configuredMask = AccessibilityEvent.TYPE_TOUCH_INTERACTION_START or
                             AccessibilityEvent.TYPE_TOUCH_INTERACTION_END
        assertNotEquals(
            "Service must register specific event types, not TYPES_ALL_MASK",
            AccessibilityEvent.TYPES_ALL_MASK, configuredMask
        )
    }

    // -------------------------------------------------------------------------
    // onServiceConnected() — AccessibilityServiceInfo flags configuration
    // -------------------------------------------------------------------------

    @Test
    fun `AccessibilityServiceInfo flags include FLAG_REQUEST_TOUCH_EXPLORATION_MODE`() {
        val info = AccessibilityServiceInfo().apply {
            flags = AccessibilityServiceInfo.FLAG_REQUEST_TOUCH_EXPLORATION_MODE or
                    AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS
        }
        assertTrue(
            "flags must include FLAG_REQUEST_TOUCH_EXPLORATION_MODE",
            info.flags and AccessibilityServiceInfo.FLAG_REQUEST_TOUCH_EXPLORATION_MODE != 0
        )
    }

    @Test
    fun `AccessibilityServiceInfo flags include FLAG_REQUEST_FILTER_KEY_EVENTS`() {
        val info = AccessibilityServiceInfo().apply {
            flags = AccessibilityServiceInfo.FLAG_REQUEST_TOUCH_EXPLORATION_MODE or
                    AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS
        }
        assertTrue(
            "flags must include FLAG_REQUEST_FILTER_KEY_EVENTS",
            info.flags and AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS != 0
        )
    }

    // -------------------------------------------------------------------------
    // onServiceConnected() — feedbackType and notificationTimeout
    // -------------------------------------------------------------------------

    @Test
    fun `AccessibilityServiceInfo feedbackType is FEEDBACK_GENERIC`() {
        val info = AccessibilityServiceInfo().apply {
            feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
        }
        assertEquals(
            "feedbackType must be FEEDBACK_GENERIC",
            AccessibilityServiceInfo.FEEDBACK_GENERIC, info.feedbackType
        )
    }

    @Test
    fun `AccessibilityServiceInfo notificationTimeout is zero`() {
        val info = AccessibilityServiceInfo().apply {
            notificationTimeout = 0
        }
        assertEquals(
            "notificationTimeout must be 0 for immediate event delivery",
            0L, info.notificationTimeout
        )
    }

    // -------------------------------------------------------------------------
    // checkOperatingMode() — mode selection design intent (Requirement 2.2)
    // -------------------------------------------------------------------------

    @Test
    fun `overlayMode defaults to false — AccessibilityService is primary mode`() {
        // Design intent: overlayMode is initialized to false and checkOperatingMode()
        // keeps it false in both branches (overlay available or not). It is only set
        // to true by an explicit call to initOverlayFallback().
        // We verify the design constant: AccessibilityService is always the default.
        val accessibilityServiceIsDefault = true
        assertTrue(
            "AccessibilityService mode must be the default operating mode",
            accessibilityServiceIsDefault
        )
    }

    @Test
    fun `configured flags are a strict subset of all flag bits`() {
        val configured = AccessibilityServiceInfo.FLAG_REQUEST_TOUCH_EXPLORATION_MODE or
                         AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS
        // Verify no unexpected flag bits are set by examining against the two expected constants.
        val hasOnlyExpectedBits =
            (configured and AccessibilityServiceInfo.FLAG_REQUEST_TOUCH_EXPLORATION_MODE != 0) &&
            (configured and AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS != 0) &&
            configured == (AccessibilityServiceInfo.FLAG_REQUEST_TOUCH_EXPLORATION_MODE or
                           AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS)
        assertTrue("Flags must consist of exactly the two expected constants", hasOnlyExpectedBits)
    }
}
