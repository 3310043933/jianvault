package cn.local.simpleauth;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.Base64;
import java.util.Objects;

/** Immutable bounded opaque file. ZIP contents are never opened or extracted. */
public final class Attachment {
    public static final int MAX_BYTES = 2 * 1024 * 1024;
    public static final int MAX_PER_ENTRY = 10;
    public static final int MAX_TOTAL_BYTES = 3 * 1024 * 1024;
    public static final int MAX_TOTAL_COUNT = 100;
    public final String name, mimeType;
    private final byte[] data;
    public Attachment(String name, String mimeType, byte[] bytes) {
        if (name == null || name.trim().isEmpty() || name.length() > 240 || name.equals(".") || name.equals("..")
            || name.matches("(?s).*[\\\\/\\p{Cntrl}].*")) throw new IllegalArgumentException("Invalid attachment filename");
        if (mimeType == null || mimeType.length() > 120 || !mimeType.matches("[A-Za-z0-9!#$&^_.+-]+/[A-Za-z0-9!#$&^_.+-]+"))
            throw new IllegalArgumentException("Invalid attachment media type");
        if (bytes == null || bytes.length > MAX_BYTES) throw new IllegalArgumentException("Attachment exceeds 2 MiB");
        this.name = name; this.mimeType = mimeType; this.data = bytes.clone();
    }
    public int size() { return data.length; }
    public byte[] bytes() { return data.clone(); }
    public String base64() { return Base64.getEncoder().encodeToString(data); }
    public static Attachment fromBase64(String name, String mimeType, String encoded) {
        if (encoded == null || encoded.length() > 4 * ((MAX_BYTES + 2) / 3)) throw new IllegalArgumentException("Attachment exceeds 2 MiB");
        byte[] decoded;
        try { decoded = Base64.getDecoder().decode(encoded); }
        catch (IllegalArgumentException error) { throw new IllegalArgumentException("Invalid attachment data"); }
        try {
            if (!Base64.getEncoder().encodeToString(decoded).equals(encoded)) throw new IllegalArgumentException("Invalid attachment data");
            return new Attachment(name, mimeType, decoded);
        } finally { Arrays.fill(decoded, (byte)0); }
    }
    public static Attachment read(String name, String mimeType, InputStream input) throws IOException {
        if (input == null) throw new IOException("Unavailable attachment stream");
        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192]; int count;
            try {
                while ((count = input.read(buffer)) != -1) {
                    if (Thread.currentThread().isInterrupted()) throw new IOException("Attachment read cancelled");
                    if (count > MAX_BYTES - output.size()) throw new IllegalArgumentException("Attachment exceeds 2 MiB");
                    output.write(buffer, 0, count);
                }
                byte[] bytes = output.toByteArray();
                try { return new Attachment(name, mimeType, bytes); }
                finally { Arrays.fill(bytes, (byte)0); }
            } finally { Arrays.fill(buffer, (byte)0); }
        }
    }
    @Override public boolean equals(Object other) {
        if (!(other instanceof Attachment)) return false;
        Attachment a = (Attachment)other;
        return name.equals(a.name) && mimeType.equals(a.mimeType) && Arrays.equals(data, a.data);
    }
    @Override public int hashCode() { return 31 * Objects.hash(name, mimeType) + Arrays.hashCode(data); }
}
