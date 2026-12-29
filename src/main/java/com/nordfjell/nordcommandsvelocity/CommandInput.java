package com.nordfjell.nordcommandsvelocity;

import com.nordfjell.CommandText;
import java.util.Locale;

final class CommandInput {
    private static final int MAX_LABEL_LENGTH = 256;

    private CommandInput() {}

    static String label(String input) {
        if (!CommandText.validInput(input)) return null;
        int start = 0;
        while (start < input.length() && input.charAt(start) == ' ') start++;
        if (start == input.length() || input.charAt(start) == '/') return null;
        int end = input.indexOf(' ', start);
        if (end < 0) end = input.length();
        if (end - start > MAX_LABEL_LENGTH) return null;
        return input.substring(start, end).toLowerCase(Locale.ROOT);
    }
}
