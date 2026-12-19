package dev.omalauncher.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class SenseVoiceModelTest {
    @Test
    fun speaksChineseAndCantonese() {
        for (tag in listOf("zh-TW", "zh-CN", "zh-HK", "yue-HK")) assertTrue(tag, SenseVoiceModel.speaks(Locale.forLanguageTag(tag)))
        for (tag in listOf("en-US", "ja-JP", "ko-KR", "de-DE")) assertFalse(tag, SenseVoiceModel.speaks(Locale.forLanguageTag(tag)))
    }

    @Test
    fun downloadIsTheModelAndTheVad() {
        assertEquals(240_193_589L, SenseVoiceModel.files.size)
    }
}
