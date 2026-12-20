package dev.failureshrink.core.model;

import java.util.Arrays;
import java.util.HexFormat;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/** An immutable snapshot of the exact file presented to the command. */
public final class Artifact {
    private final byte[] bytes;
    private final String id;

    public Artifact(byte[] bytes) {
        this.bytes = bytes.clone();
        try {
            id = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(this.bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public String id() { return id; }
    public int size() { return bytes.length; }
    public byte[] bytes() { return bytes.clone(); }
    public boolean contains(byte[] other) { return Arrays.equals(bytes, other); }
}
