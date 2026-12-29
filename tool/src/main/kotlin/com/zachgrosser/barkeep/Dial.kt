package com.zachgrosser.barkeep

import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.thelightphone.lp3Keyboard.ui.LightDeviceKeys
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow

// The dial on the side of the phone sends a key press for every notch. 1 is up, -1 is down, and 0
// is some other key.
fun dialTurn(keyCode: Int): Int = when (LightDeviceKeys.mapping[keyCode]) {
    LightDeviceKeys.RotaryTurnUp -> 1
    LightDeviceKeys.RotaryTurnDown -> -1
    else -> 0
}

// Passes turns on to whatever is on the screen. The screen's onKeyDown calls [turn].
class Dial {

    private val flow = MutableSharedFlow<Int>(extraBufferCapacity = 32)
    val turns: Flow<Int> = flow

    fun turn(keyCode: Int): Boolean {
        val turn = dialTurn(keyCode)
        return turn != 0 && flow.tryEmit(turn)
    }
}

// A sixth of the screen for each notch.
@Composable
fun ScrollWithDial(scroll: ScrollState, turns: Flow<Int>) {
    LaunchedEffect(scroll, turns) {
        turns.collect { turn -> scroll.animateScrollBy(-turn * scroll.viewportSize / 6f, tween(80)) }
    }
}
