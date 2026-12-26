package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.SnapchatControls.Role
import `in`.goldenskaraoke.sankalp.brain.SnapRequest
import org.junit.Assert.*
import org.junit.Test

class SnapchatControlsTest {
    private val camera = listOf(Role.Flash, Role.Shutter, Role.Flip)
    private val preview = listOf(Role.TextTool, Role.Draw, Role.Save)
    private val prefix = SnapchatControls.PACKAGE + ":id/"

    @Test fun exactRoleOnly() {
        assertEquals(Role.Shutter, SnapchatControls.role(prefix + "capture_button", "Take a Snap"))
        assertEquals(Role.Shutter, SnapchatControls.role(null, "Take a photo"))
        assertEquals(Role.Save, SnapchatControls.role(prefix + "save_button", "Save"))
        assertNull(SnapchatControls.role("different.app:id/capture_button", "Take a photo"))
        assertEquals(Role.Ambiguous, SnapchatControls.role(prefix + "send_button", "Take a Snap"))
        assertEquals(Role.Ambiguous, SnapchatControls.role(prefix + "capture_button", "Send Snap"))
        assertEquals(Role.Ambiguous, SnapchatControls.role(prefix + "save_button", "Save and send"))
        for (name in listOf("Send", "Send To", "My Story", "Save", "Shutter", "Capture", "Share snap")) {
            assertNull(SnapchatControls.role(null, name))
        }
    }

    @Test fun needsIndependentCameraControlsAndOneShutter() {
        assertEquals(1, SnapchatControls.target(SnapRequest.Photo, camera))
        for (nodes in listOf(camera + Role.Shutter, camera + Role.Save, camera + Role.TextTool, camera + Role.Ambiguous,
            listOf(Role.Shutter), listOf(Role.Shutter, Role.Flip), listOf(Role.Shutter, Role.Flash), preview)) {
            assertNull(SnapchatControls.target(SnapRequest.Photo, nodes))
        }
    }

    @Test fun saveOnlyOnUnambiguousPreview() {
        assertEquals(2, SnapchatControls.target(SnapRequest.Save, preview))
        for (nodes in listOf(preview + Role.Save, preview + Role.Shutter, preview + Role.Flip, camera,
            listOf(Role.Save), listOf(Role.Save, Role.TextTool))) {
            assertNull(SnapchatControls.target(SnapRequest.Save, nodes))
        }
        for (action in listOf(SnapRequest.Streaks, SnapRequest.Launch, SnapRequest.Manual)) {
            assertNull(SnapchatControls.target(action, camera))
            assertNull(SnapchatControls.target(action, preview))
        }
    }

    @Test fun oldOrUnrelatedPreviewNeverMatches() {
        val permit = SnapchatControls.Preview("owner", 12, 1000)
        assertTrue(permit.matches("owner", 12, 2000))
        assertFalse(permit.matches("other", 12, 2000))
        assertFalse(permit.matches("owner", 13, 2000))
        assertFalse(permit.matches("owner", 12, 999))
        assertFalse(permit.matches("owner", 12, 46001))
    }

    @Test fun rejectDuplicatedCameraOrEditorControls() {
        assertNull(SnapchatControls.target(SnapRequest.Photo, camera + Role.Flip))
        assertNull(SnapchatControls.target(SnapRequest.Photo, camera + Role.Flash))
        assertNull(SnapchatControls.target(SnapRequest.Save, preview + Role.TextTool))
        assertNull(SnapchatControls.target(SnapRequest.Save, preview + Role.Draw))
    }

    @Test fun regionalControlsStillRequireAnExactMatch() {
        assertEquals(Role.Shutter, SnapchatControls.role(prefix + "camera_capture_button", "படம் எடு"))
        assertEquals(Role.Shutter, SnapchatControls.role(prefix + "shutter_button", "ફોટો લો"))
        assertEquals(Role.TextTool, SnapchatControls.role(null, "টেক্সট যোগ করুন"))
        assertEquals(Role.Draw, SnapchatControls.role(null, "আঁকুন"))
        assertEquals(Role.Ambiguous, SnapchatControls.role(prefix + "shutter_button", "ছবি তুলুন এবং পাঠান"))
        assertNull(SnapchatControls.role(null, "Save to story"))
    }
}
