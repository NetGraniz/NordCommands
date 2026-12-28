package com.nordfjell;

/** Shared limits only. Paper and Velocity supply different command syntax. */
public final class CommandText {
    private CommandText() {}

    public static boolean validInput(String text) {
        return text != null && !text.isEmpty() && text.length() <= 32767 && !hasControl(text);
    }

    public static boolean hasControl(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isISOControl(c) || c == 0x2028 || c == 0x2029) return true;
        }
        return false;
    }
}
