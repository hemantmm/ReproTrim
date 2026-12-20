package dev.failureshrink.cli;

import dev.failureshrink.core.execution.CommandTemplate;
import java.nio.file.*;
import java.util.*;

final class ReplayCommand {
    private ReplayCommand() {}

    /** Arbitrary operands may be credentials or inline programs. Only expose known file operands. */
    static String render(CommandTemplate command, Path reduced) {
        List<String> args = command.arguments();
        var words = new ArrayList<String>();
        for (int i = 0; i < args.size(); i++) {
            String arg = args.get(i);
            if (arg.equals("{input}") || arg.matches("--[a-zA-Z0-9_-]+=[{]input[}]"))
                words.add(quote(arg.replace("{input}", reduced.toString())));
            else if (i == 0 || isScriptOperand(args, i) || (i == 1 && arg.equals("-jar")))
                words.add(quote(arg));
            else words.add("\"$" + "{FAILURE_SHRINK_ARG_" + i + ":?supply original expanded argument " + i + "}\"");
        }
        return String.join(" ", words);
    }

    private static boolean isScriptOperand(List<String> args, int i) {
        boolean firstScript = i == 1 || (i == 2 && args.get(1).equals("-jar"));
        if (!firstScript) return false;
        try {
            var p = Path.of(args.get(i));
            return p.isAbsolute() && Files.isRegularFile(p);
        } catch (InvalidPathException e) {
            return false;
        }
    }
    private static String quote(String arg) { return "'" + arg.replace("'", "'\\''") + "'"; }
}
