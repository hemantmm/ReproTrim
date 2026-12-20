package dev.failureshrink.cli;

import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Spec;

@Command(name="failure-shrink", mixinStandardHelpOptions=true, version="FailureShrink 0.1.0",
        description="Reduce JSON while preserving an observed failure.", subcommands=RunCommand.class)
public final class Main implements Runnable {
    @Spec CommandLine.Model.CommandSpec spec;
    public void run() { spec.commandLine().usage(spec.commandLine().getOut()); }
    public static void main(String[] args) { System.exit(new CommandLine(new Main()).execute(args)); }
}
