package dev.failureshrink.core.execution;

import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Tokenization and placeholder substitution never involve a shell. */
public record CommandTemplate(List<String> arguments) {
    public CommandTemplate {
        arguments = List.copyOf(arguments);
        if (arguments.isEmpty() || arguments.getFirst().isBlank())
            throw new IllegalArgumentException("Provide a command with an executable.");
        if (arguments.stream().noneMatch(a -> a.contains("{input}")))
            throw new IllegalArgumentException("The command must contain {input}.");
    }

    public static CommandTemplate parse(String source, Path base) {
        var args = new ArrayList<String>();
        var token = new StringBuilder();
        char quote = 0;
        boolean started = false;
        for (int i = 0; i < source.length(); i++) {
            char c = source.charAt(i);
            if (quote == 0 && Character.isWhitespace(c)) {
                if (started) {
                    args.add(token.toString());
                    token.setLength(0);
                    started = false;
                }
                continue;
            }
            started = true;
            if (c == quote && quote != 0) {
                quote = 0;
            } else if (quote == 0 && (c == '"' || c == '\'')) {
                quote = c;
            } else if (c == '\\' && quote != '\'' && i + 1 < source.length()
                    && escapable(source.charAt(i + 1))) {
                token.append(source.charAt(++i));
            } else {
                token.append(c);
            }
        }
        if (quote != 0) throw new IllegalArgumentException("Unclosed quote in command.");
        if (started) args.add(token.toString());
        // Existing file operands (scripts, jars, fixtures) survive the isolated working directory.
        for (int i = 0; i < args.size(); i++) {
            String arg = args.get(i);
            if (arg.isEmpty() || arg.startsWith("-") || arg.contains("{input}")) continue;
            try {
                Path path = base.resolve(arg);
                if (Files.isRegularFile(path)) args.set(i, path.toAbsolutePath().normalize().toString());
            } catch (InvalidPathException ignored) {
                // An arbitrary program argument need not be a filesystem path.
            }
        }
        return new CommandTemplate(args);
    }

    private static boolean escapable(char c) {
        return Character.isWhitespace(c) || c == '\\' || c == '\'' || c == '"';
    }

    public List<String> expand(Path input) {
        return arguments.stream().map(a -> a.replace("{input}", input.toAbsolutePath().toString())).toList();
    }
}
