package dev.omalauncher.voice

import android.content.Context
import dev.omalauncher.voice.ModelFiles.Part
import java.util.Locale

internal object SenseVoiceModel {
    private const val HF = "https://huggingface.co/csukuangfj/sherpa-onnx-sense-voice-zh-en-ja-ko-yue-2024-07-17/resolve/2365baeacb507f821a0c8120fcee3d484dba7a07"
    const val MODEL = "sense-voice-small-int8"
    const val VAD = "silero_vad.onnx"

    private val PARTS =
        listOf(
            Part("$MODEL/model.int8.onnx", "$HF/model.int8.onnx", 239_233_841, "c71f0ce00bec95b07744e116345e33d8cbbe08cef896382cf907bf4b51a2cd51"),
            Part("$MODEL/tokens.txt", "$HF/tokens.txt", 315_894, "f449eb28dc567533d7fa59be34e2abca8784f771850c78a47fb731a31429a1dc"),
            Part(VAD, "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/silero_vad.onnx", 643_854, "9e2449e1087496d8d4caba907f23e0bd3f78d91fa552479bb9c23ac09cbb1fd6"),
        )

    val files = ModelFiles("sensevoice", "speech-zh", PARTS, pref = "sensevoice")

    private val LANGUAGES = setOf("zh", "yue")

    fun speaks(locale: Locale) = locale.language in LANGUAGES

    fun dir(context: Context) = files.dir(context)

    fun used(
        context: Context,
        locale: Locale,
    ) = speaks(locale) && files.used(context)
}
