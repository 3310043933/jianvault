package cn.local.simpleauth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;

/** File-picker handoff contains only indices and a digest, never vault plaintext. */
final class AttachmentTarget {
    final int accountIndex, attachmentIndex;
    private final byte[] digest;
    AttachmentTarget(VaultState state, int accountIndex, int attachmentIndex) throws Exception {
        if (accountIndex < 0 || accountIndex >= state.accounts.size() || attachmentIndex < -1
            || attachmentIndex >= state.accounts.get(accountIndex).login.attachments.size()) throw new IllegalArgumentException("Attachment target changed");
        this.accountIndex = accountIndex; this.attachmentIndex = attachmentIndex; this.digest = digest(state);
    }
    boolean matches(VaultState state) throws Exception {
        return accountIndex < state.accounts.size() && MessageDigest.isEqual(digest, digest(state));
    }
    private static byte[] digest(VaultState state) throws Exception {
        byte[] plain = VaultCodec.encode(state).getBytes(StandardCharsets.UTF_8);
        try { return MessageDigest.getInstance("SHA-256").digest(plain); }
        finally { Arrays.fill(plain, (byte)0); }
    }
}
