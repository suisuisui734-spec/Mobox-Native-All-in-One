package com.suisuisui.moboxnative;

import android.view.KeyEvent;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

import static org.junit.Assert.assertEquals;

public class GamepadKeyMapperTest {
    @Test public void mapsCommonButtonsToKeyboardFallback() {
        assertEquals(KeyEvent.KEYCODE_SPACE, GamepadKeyMapper.keyForButton(KeyEvent.KEYCODE_BUTTON_A));
        assertEquals(KeyEvent.KEYCODE_E, GamepadKeyMapper.keyForButton(KeyEvent.KEYCODE_BUTTON_B));
        assertEquals(KeyEvent.KEYCODE_Q, GamepadKeyMapper.keyForButton(KeyEvent.KEYCODE_BUTTON_X));
        assertEquals(KeyEvent.KEYCODE_ENTER, GamepadKeyMapper.keyForButton(KeyEvent.KEYCODE_BUTTON_START));
    }

    @Test public void ignoresUnmappedGamepadButtons() {
        assertEquals(KeyEvent.KEYCODE_UNKNOWN,
                GamepadKeyMapper.keyForButton(KeyEvent.KEYCODE_BUTTON_THUMBL));
    }

    @Test public void mapsAnalogAndHatAxesWithDeadZone() {
        Set<Integer> expected = new HashSet<>(Arrays.asList(
                KeyEvent.KEYCODE_W, KeyEvent.KEYCODE_D));
        assertEquals(expected, GamepadKeyMapper.axisKeys(0.8f, -0.7f, 0f, 0f, 0.25f));
    }

    @Test public void mapsHatAxisAndIgnoresCenteredStickNoise() {
        assertEquals(Collections.singleton(KeyEvent.KEYCODE_A),
                GamepadKeyMapper.axisKeys(0.04f, 0.03f, -1f, 0f, 0.25f));
        assertEquals(Collections.emptySet(),
                GamepadKeyMapper.axisKeys(0.08f, -0.09f, 0f, 0f, 0.25f));
    }
}
