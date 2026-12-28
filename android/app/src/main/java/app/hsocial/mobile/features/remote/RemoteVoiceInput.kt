package app.hsocial.mobile.features.remote

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

enum class RemoteVoicePhase {
    Idle,
    Authorizing,
    Listening,
    Stopping,
}

data class RemoteVoiceState(
    val phase: RemoteVoicePhase = RemoteVoicePhase.Idle,
    val transcript: String = "",
    val errorMessage: String? = null,
) {
    val isActive: Boolean
        get() = phase == RemoteVoicePhase.Authorizing || phase == RemoteVoicePhase.Listening

    val trimmedTranscript: String
        get() = transcript.trim()

    val canSendTranscript: Boolean
        get() = errorMessage == null && trimmedTranscript.isNotEmpty()
}

/**
 * 端侧离线语音输入控制器（与 iOS RemoteVoiceInput.swift P1-11 隐私与状态机边界严格一致）：
 * - 单调 generation 防止 cancel/stop 后迟到回调污染新状态；
 * - 严格校验麦克风运行时权限与 Android 12+ On-Device 端侧识别能力，不支持时直接 fail-closed，
 *   绝不静默降级至云端语音识别；
 * - 错误状态下禁止一键发送截断残留文本（canSendTranscript == false）。
 */
class RemoteVoiceInput(
    private val context: Context? = null,
) {
    private val _state = MutableStateFlow(RemoteVoiceState())
    val state: StateFlow<RemoteVoiceState> = _state.asStateFlow()

    private var generation: Int = 0
    private var recognizer: SpeechRecognizer? = null

    val current: RemoteVoiceState get() = _state.value

    fun toggle() {
        if (_state.value.isActive) {
            stop()
        } else {
            start()
        }
    }

    fun reportPermissionDenied() {
        generation++
        teardownRecognizer()
        _state.value = RemoteVoiceState(
            phase = RemoteVoicePhase.Idle,
            transcript = "",
            errorMessage = "请在系统设置中允许 hsocial 使用「麦克风」",
        )
    }

    fun start() {
        val ctx = context
        if (ctx == null) {
            _state.value = RemoteVoiceState(
                phase = RemoteVoicePhase.Idle,
                transcript = "",
                errorMessage = "当前设备或系统不支持本机离线语音识别，为保护隐私已停止录音",
            )
            return
        }
        val gen = ++generation
        teardownRecognizer()
        _state.value = RemoteVoiceState(
            phase = RemoteVoicePhase.Authorizing,
            transcript = "",
            errorMessage = null,
        )

        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            _state.value = RemoteVoiceState(
                phase = RemoteVoicePhase.Idle,
                transcript = "",
                errorMessage = "请在系统设置中允许 hsocial 使用「麦克风」",
            )
            return
        }

        // P1-11A（与 iOS 保持一致）：严格要求系统端侧离线语音识别，绝不静默走云端网络
        val onDeviceAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(ctx) }.getOrDefault(false)
        if (!onDeviceAvailable) {
            _state.value = RemoteVoiceState(
                phase = RemoteVoicePhase.Idle,
                transcript = "",
                errorMessage = "当前设备或系统不支持本机离线语音识别，为保护隐私已停止录音",
            )
            return
        }

        val sr = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(ctx)
            } else {
                null
            }
        } catch (_: Throwable) {
            null
        }
        if (sr == null) {
            _state.value = RemoteVoiceState(
                phase = RemoteVoicePhase.Idle,
                transcript = "",
                errorMessage = "无法启动本机离线语音识别引擎",
            )
            return
        }
        recognizer = sr
        sr.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                if (gen != generation) return
                _state.value = _state.value.copy(phase = RemoteVoicePhase.Listening, errorMessage = null)
            }

            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit

            override fun onEndOfSpeech() {
                if (gen != generation) return
                _state.value = _state.value.copy(phase = RemoteVoicePhase.Stopping)
            }

            override fun onError(error: Int) {
                if (gen != generation) return
                val msg = when (error) {
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "请先授予麦克风权限"
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "未识别到语音内容"
                    SpeechRecognizer.ERROR_AUDIO -> "麦克风采集失败"
                    SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
                    SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> "当前语言未安装本机离线语音包"
                    else -> "语音识别中断（错误码 $error）"
                }
                teardownRecognizer()
                _state.value = RemoteVoiceState(
                    phase = RemoteVoicePhase.Idle,
                    transcript = _state.value.transcript,
                    errorMessage = msg,
                )
            }

            override fun onResults(results: Bundle?) {
                if (gen != generation) return
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                teardownRecognizer()
                _state.value = RemoteVoiceState(
                    phase = RemoteVoicePhase.Idle,
                    transcript = text.ifBlank { _state.value.transcript },
                    errorMessage = null,
                )
            }

            override fun onPartialResults(partialResults: Bundle?) {
                if (gen != generation) return
                val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                if (text.isNotEmpty()) {
                    _state.value = _state.value.copy(transcript = text, errorMessage = null)
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag().ifBlank { "zh-CN" })
        }
        try {
            sr.startListening(intent)
        } catch (_: Throwable) {
            teardownRecognizer()
            _state.value = RemoteVoiceState(
                phase = RemoteVoicePhase.Idle,
                transcript = "",
                errorMessage = "无法启动语音采集，请检查麦克风权限",
            )
        }
    }

    fun stop() {
        generation++
        runCatching { recognizer?.stopListening() }
        teardownRecognizer()
        _state.value = _state.value.copy(phase = RemoteVoicePhase.Idle)
    }

    fun cancel() {
        generation++
        runCatching { recognizer?.cancel() }
        teardownRecognizer()
        _state.value = RemoteVoiceState(
            phase = RemoteVoicePhase.Idle,
            transcript = "",
            errorMessage = null,
        )
    }

    fun consumeTranscript(): String? {
        val current = _state.value
        if (!current.canSendTranscript) return null
        val text = current.trimmedTranscript
        cancel()
        return text
    }

    fun setTestStateForVerification(
        phase: RemoteVoicePhase = RemoteVoicePhase.Idle,
        transcript: String = "",
        errorMessage: String? = null,
    ) {
        _state.value = RemoteVoiceState(phase, transcript, errorMessage)
    }

    private fun teardownRecognizer() {
        runCatching { recognizer?.destroy() }
        recognizer = null
    }
}
