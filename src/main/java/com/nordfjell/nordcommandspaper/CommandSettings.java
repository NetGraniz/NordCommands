package com.nordfjell.nordcommandspaper;

import com.nordfjell.CommandText;
import java.util.regex.Pattern;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.*;
import java.nio.file.*;
import java.util.*;
import org.yaml.snakeyaml.*;
import org.yaml.snakeyaml.constructor.SafeConstructor;

/** Immutable, strictly parsed policy. Never coerces an argument-bearing entry into a root. */
public record CommandSettings(Set<String> allowed, String deniedMessage) {
    private static final int MAX_BYTES = 1024 * 1024;
    private static final int MAX_COMMANDS = 256;
    private static final Pattern LABEL = Pattern.compile("[A-Za-z0-9_-]{1,64}");

    public CommandSettings {
        allowed = Set.copyOf(allowed);
        Objects.requireNonNull(deniedMessage);
    }

    public static CommandSettings load(Path file) throws IOException {
        if (!Files.isRegularFile(file) || Files.size(file) > MAX_BYTES)
            throw new IOException("Configuration missing, unreadable or oversized.");
        byte[] bytes;
        try (var input = Files.newInputStream(file)) {
            bytes = input.readNBytes(MAX_BYTES + 1);
        }
        if (bytes.length > MAX_BYTES) throw new IOException("Configuration size limit.");
        String text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
        try {
            return parse(text);
        } catch (RuntimeException e) {
            throw new IOException("Invalid YAML.", e);
        }
    }

    private static CommandSettings parse(String text) throws IOException {
        LoaderOptions options = new LoaderOptions();
        options.setAllowDuplicateKeys(false);
        options.setCodePointLimit(MAX_BYTES);
        options.setNestingDepthLimit(8);
        options.setMaxAliasesForCollections(0);
        Object value = new Yaml(new SafeConstructor(options)).load(text);
        if (!(value instanceof Map<?, ?> root))
            throw new IOException("Configuration must be a map.");
        if (!Set.of("allowed-commands", "denied-message").containsAll(root.keySet()))
            throw new IOException("Unknown configuration field.");
        Set<String> commands = labels(root.get("allowed-commands"));
        Object denial =
                root.containsKey("denied-message")
                        ? root.get("denied-message")
                        : "No such command.";
        if (!(denial instanceof String message)
                || message.length() > 512
                || CommandText.hasControl(message))
            throw new IOException("Invalid denied-message.");
        return new CommandSettings(commands, message);
    }

    private static Set<String> labels(Object value) throws IOException {
        if (!(value instanceof List<?> entries) || entries.size() > MAX_COMMANDS)
            throw new IOException("allowed-commands must be a bounded list.");
        Set<String> commands = new HashSet<>();
        for (Object entry : entries) {
            if (!(entry instanceof String label) || !LABEL.matcher(label).matches())
                throw new IOException("Each allowed-commands entry must be a bare command label.");
            commands.add(label.toLowerCase(Locale.ROOT));
        }
        return commands;
    }

    public boolean allows(String label) {
        return label != null
                && !label.contains(":")
                && allowed.contains(label.toLowerCase(Locale.ROOT));
    }
}
