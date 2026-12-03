package br.com.logibot.ui.feedback

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import br.com.logibot.R
import br.com.logibot.game.GameEffect
import kotlinx.coroutines.flow.Flow

/**
 * Sons curtos (placeholders originais em res/raw) e vibrações. Respeita as configurações do jogador
 * e o modo silencioso/vibrar do aparelho (sem som fora do modo normal).
 */
class SoundBank(context: Context) {
    private val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val pool = SoundPool.Builder()
        .setMaxStreams(4)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build(),
        ).build()
    private val ids: Map<GameEffect, Int> = mapOf(
        GameEffect.CLICK to pool.load(context, R.raw.sfx_click, 1),
        GameEffect.STEP to pool.load(context, R.raw.sfx_step, 1),
        GameEffect.PICK to pool.load(context, R.raw.sfx_pick, 1),
        GameEffect.DROP to pool.load(context, R.raw.sfx_drop, 1),
        GameEffect.TOGGLE to pool.load(context, R.raw.sfx_toggle, 1),
        GameEffect.ACTIVATE to pool.load(context, R.raw.sfx_activate, 1),
        GameEffect.FAIL to pool.load(context, R.raw.sfx_fail, 1),
        GameEffect.WIN to pool.load(context, R.raw.sfx_win, 1),
    )

    fun play(e: GameEffect) {
        if (audio.ringerMode != AudioManager.RINGER_MODE_NORMAL) return // modo silencioso/vibrar
        ids[e]?.let { pool.play(it, 1f, 1f, 1, 0, 1f) }
    }

    fun release() = pool.release()
}

object Haptics {
    fun perform(view: View, e: GameEffect) {
        val constant = when (e) {
            GameEffect.CLICK -> HapticFeedbackConstants.KEYBOARD_TAP
            GameEffect.PICK, GameEffect.DROP, GameEffect.TOGGLE -> HapticFeedbackConstants.CLOCK_TICK
            GameEffect.ACTIVATE -> HapticFeedbackConstants.VIRTUAL_KEY
            GameEffect.FAIL -> if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS
            GameEffect.WIN -> if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.LONG_PRESS
            GameEffect.STEP -> return
        }
        view.performHapticFeedback(constant)
    }
}

/** Toca os efeitos emitidos pelo ViewModel conforme as preferências. */
@Composable
fun FeedbackEffects(effects: Flow<GameEffect>, soundEnabled: Boolean, hapticsEnabled: Boolean) {
    val context = LocalContext.current
    val view = LocalView.current
    val bank = remember { SoundBank(context.applicationContext) }
    DisposableEffect(bank) { onDispose { bank.release() } }
    val sound by rememberUpdatedState(soundEnabled)
    val haptic by rememberUpdatedState(hapticsEnabled)
    LaunchedEffect(effects) {
        effects.collect { e ->
            if (sound) bank.play(e)
            if (haptic) Haptics.perform(view, e)
        }
    }
}
