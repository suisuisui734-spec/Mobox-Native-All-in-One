package com.suisuisui.moboxnative;

import android.view.KeyEvent;

import java.util.LinkedHashSet;
import java.util.Set;

/** Conservative gamepad-to-keyboard fallback for games that accept keyboard input only. */
final class GamepadKeyMapper {
    private GamepadKeyMapper() {}

    static int keyForButton(int buttonCode) {
        switch (buttonCode) {
            case KeyEvent.KEYCODE_BUTTON_A: return KeyEvent.KEYCODE_SPACE;
            case KeyEvent.KEYCODE_BUTTON_B: return KeyEvent.KEYCODE_E;
            case KeyEvent.KEYCODE_BUTTON_X: return KeyEvent.KEYCODE_Q;
            case KeyEvent.KEYCODE_BUTTON_Y: return KeyEvent.KEYCODE_R;
            case KeyEvent.KEYCODE_BUTTON_L1: return KeyEvent.KEYCODE_SHIFT_LEFT;
            case KeyEvent.KEYCODE_BUTTON_R1: return KeyEvent.KEYCODE_CTRL_LEFT;
            case KeyEvent.KEYCODE_BUTTON_L2: return KeyEvent.KEYCODE_ALT_LEFT;
            case KeyEvent.KEYCODE_BUTTON_R2: return KeyEvent.KEYCODE_TAB;
            case KeyEvent.KEYCODE_BUTTON_START: return KeyEvent.KEYCODE_ENTER;
            case KeyEvent.KEYCODE_BUTTON_SELECT: return KeyEvent.KEYCODE_ESCAPE;
            default: return KeyEvent.KEYCODE_UNKNOWN;
        }
    }

    static Set<Integer> axisKeys(float x, float y, float hatX, float hatY, float deadZone) {
        float threshold = Float.isNaN(deadZone) ? 0.25f : Math.max(0.1f, Math.min(0.8f, deadZone));
        float horizontal = useHat(hatX, x, threshold);
        float vertical = useHat(hatY, y, threshold);
        Set<Integer> result = new LinkedHashSet<>();
        if (horizontal <= -threshold) result.add(KeyEvent.KEYCODE_A);
        if (horizontal >= threshold) result.add(KeyEvent.KEYCODE_D);
        if (vertical <= -threshold) result.add(KeyEvent.KEYCODE_W);
        if (vertical >= threshold) result.add(KeyEvent.KEYCODE_S);
        return result;
    }

    private static float useHat(float hat, float axis, float threshold) {
        return !Float.isNaN(hat) && Math.abs(hat) >= threshold ? hat : axis;
    }
}
