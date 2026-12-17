package com.example

import com.example.data.model.SfxEffect
import com.example.data.model.UltronTaskMode
import com.example.data.model.VoiceIdentityPreset
import com.example.ui.theme.TacticalAccentPresets
import org.junit.Assert.assertEquals
import org.junit.Test

class ExampleUnitTest {
    @Test
    fun tacticalCatalogs_haveExpectedCounts() {
        assertEquals(9, UltronTaskMode.entries.size)
        assertEquals(5, VoiceIdentityPreset.entries.size)
        assertEquals(8, SfxEffect.entries.size)
        assertEquals("#FF1F43", TacticalAccentPresets.first().hex)
    }
}
