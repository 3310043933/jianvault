package cn.local.simpleauth;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import javax.crypto.spec.SecretKeySpec;
import org.json.JSONObject;

public final class AttachmentTest {
    private static int count;
    private static void check(boolean value, String message) { count++; if (!value) throw new AssertionError(message); }
    private interface Work { void run() throws Exception; }
    private static void reject(Work work, String message) throws Exception {
        boolean failed = false; try { work.run(); } catch (IllegalArgumentException expected) { failed = true; }
        check(failed, message);
    }
    private static Otp.Account entry(Attachment... files) {
        return Otp.Account.passwordEntry("Synthetic site", new LoginDetails("https://example.invalid", "synthetic-user", "synthetic-password", "notes", Arrays.asList(files)));
    }
    private static VaultState state(Otp.Account... accounts) { return new VaultState(Arrays.asList(accounts), Collections.emptyList()); }
    private static void different(Otp.Account a, Otp.Account b, String message) {
        VaultMerge.Result result = VaultMerge.merge(state(a), state(b));
        check(result.added == 1 && result.skipped == 0 && result.state.accounts.size() == 2, message);
    }
    public static void main(String[] args) throws Exception {
        byte[] binary = new byte[256]; for (int i = 0; i < binary.length; i++) binary[i] = (byte)i;
        Attachment file = new Attachment("合成-test.zip", "application/zip", binary);
        check(file.size() == 256, "Binary size");
        check(Arrays.equals(file.bytes(), binary), "All byte values preserved");
        binary[0] = 33; check(file.bytes()[0] == 0, "Constructor makes defensive copy");
        byte[] copy = file.bytes(); copy[0] = 44; check(file.bytes()[0] == 0, "Getter makes defensive copy");
        Attachment decoded = Attachment.fromBase64(file.name, file.mimeType, file.base64());
        check(file.equals(decoded) && file.hashCode() == decoded.hashCode(), "Canonical binary round trip");
        check(!file.equals(null) && !file.equals("file"), "Value equality type checks");
        reject(() -> new Attachment("../escape.zip", "application/zip", new byte[0]), "Traversal filename rejected");
        reject(() -> new Attachment("a\\b.zip", "application/zip", new byte[0]), "Backslash filename rejected");
        reject(() -> new Attachment("a\nb.zip", "application/zip", new byte[0]), "Control filename rejected");
        reject(() -> new Attachment("..", "application/zip", new byte[0]), "Parent filename rejected");
        reject(() -> new Attachment(" ", "application/zip", new byte[0]), "Blank filename rejected");
        reject(() -> new Attachment(null, "application/zip", new byte[0]), "Null filename rejected");
        reject(() -> new Attachment("a".repeat(241), "application/zip", new byte[0]), "Long filename rejected");
        reject(() -> new Attachment("ok", "text/plain\r\ninvalid", new byte[0]), "MIME controls rejected");
        reject(() -> new Attachment("ok", null, new byte[0]), "Null MIME rejected");
        reject(() -> new Attachment("ok", "application/octet-stream", null), "Null bytes rejected");
        reject(() -> new Attachment("ok", "application/octet-stream", new byte[Attachment.MAX_BYTES+1]), "Oversized bytes rejected");
        Attachment maximum = new Attachment("maximum.bin", "application/octet-stream", new byte[Attachment.MAX_BYTES]);
        check(maximum.size() == Attachment.MAX_BYTES, "Exact file limit accepted");
        check(new Attachment("empty.txt", "text/plain", new byte[0]).size() == 0, "Empty file allowed");
        reject(() -> Attachment.fromBase64("ok", "text/plain", "%%%"), "Malformed Base64 rejected");
        reject(() -> Attachment.fromBase64("ok", "text/plain", "AB=="), "Noncanonical trailing bits rejected");
        reject(() -> Attachment.fromBase64("ok", "text/plain", "AA"), "Noncanonical padding rejected");
        reject(() -> Attachment.fromBase64("ok", "text/plain", "A".repeat(4*((Attachment.MAX_BYTES+2)/3)+1)), "Encoded length bounded before decode");
        check(Attachment.read(file.name, file.mimeType, new ByteArrayInputStream(file.bytes())).equals(file), "Stream read exact bytes");
        reject(() -> Attachment.read("too-big", "application/octet-stream", new ByteArrayInputStream(new byte[Attachment.MAX_BYTES+1]) {
            @Override public int available() { return 0; }
        }), "Actual stream bounded even with false metadata");

        ArrayList<Attachment> mutable = new ArrayList<>(); mutable.add(file);
        LoginDetails login = new LoginDetails("url", "user", "password", "note", mutable);
        mutable.clear(); check(login.attachments.size() == 1, "Login takes immutable snapshot");
        boolean immutable = false; try { login.attachments.clear(); } catch (UnsupportedOperationException expected) { immutable = true; }
        check(immutable, "Attachment list cannot mutate");
        reject(() -> login.withAttachments(Collections.nCopies(11, file)), "Per-entry count bounded");
        reject(() -> login.withAttachments(Collections.singletonList(null)), "Null attachment rejected");
        reject(() -> login.withAttachments(null), "Null list rejected");
        check(new LoginDetails("", "", "", "", Collections.singletonList(file)).isEmpty() == false, "Attachments are login data");
        check(login.withAttachments(Collections.emptyList()).password.equals("password"), "Removing attachment preserves password");
        check(entry(file).withTitle("Renamed").withGroup("").login.attachments.get(0).equals(file), "Rename and move preserve attachments");
        Attachment oneMiB = new Attachment("one.bin", "application/octet-stream", new byte[1024*1024]);
        check(state(entry(maximum, oneMiB)).accounts.size() == 1, "Exact vault byte budget accepted");
        reject(() -> state(entry(maximum, maximum)), "Vault total bytes bounded");
        List<Otp.Account> many = new ArrayList<>(); Attachment empty = new Attachment("empty", "text/plain", new byte[0]);
        for (int i=0;i<10;i++) many.add(entry(Collections.nCopies(10, empty).toArray(new Attachment[0])));
        check(new VaultState(many, Collections.emptyList()).accounts.size() == 10, "Exact vault file-count limit accepted");
        many.add(entry(empty)); reject(() -> new VaultState(many, Collections.emptyList()), "Vault file count bounded");

        VaultState original = state(entry(file)); String encoded = VaultCodec.encode(original);
        check(new JSONObject(encoded).getInt("format") == 3, "Attachments use fail-closed format 3");
        VaultState restored = VaultCodec.decode(encoded);
        check(restored.accounts.get(0).login.attachments.get(0).equals(file), "Vault decode preserves metadata and bytes");
        check(new JSONObject(VaultCodec.encode(state(entry()))).getInt("format") == 2, "No-attachment schema stays compatible");
        check(VaultCodec.decode(VaultCodec.encode(state(entry()))).accounts.get(0).login.attachments.isEmpty(), "Legacy records have empty attachments");
        JSONObject downgraded = new JSONObject(encoded).put("format",2);
        reject(() -> VaultCodec.decode(downgraded.toString()), "Downgraded schema with attachments rejected");
        JSONObject malformed = new JSONObject(encoded);
        malformed.getJSONArray("accounts").getJSONObject(0).getJSONObject("login").getJSONArray("attachments").getJSONObject(0).put("data","%%%bad");
        reject(() -> VaultCodec.decode(malformed.toString()), "Corrupt attachment import rejected");
        byte[] plain = VaultCodec.encodeForStorage(original);
        byte[] encrypted = VaultCipher.encrypt(plain, new SecretKeySpec(new byte[32],"AES"));
        check(!new String(encrypted,StandardCharsets.ISO_8859_1).contains("synthetic-password"), "Storage ciphertext hides credentials");
        byte[] decrypted = VaultCipher.decrypt(encrypted,new SecretKeySpec(new byte[32],"AES"));
        check(VaultCodec.decode(new String(decrypted,StandardCharsets.UTF_8)).accounts.get(0).login.attachments.get(0).equals(file), "Encrypted storage round trip");
        String backup = BackupCodec.encrypt(original,"Synthetic-Backup-Key-Only".toCharArray());
        check(BackupCodec.decrypt(backup,"Synthetic-Backup-Key-Only".toCharArray()).accounts.get(0).login.attachments.get(0).equals(file), "Portable encrypted backup includes attachment");
        check(VaultMerge.merge(original,restored).skipped == 1, "Identical attachment record skipped");
        different(entry(),entry(file),"Missing versus present attachment imported");
        different(entry(file),entry(new Attachment("different.zip",file.mimeType,file.bytes())),"Filename difference imported");
        different(entry(file),entry(new Attachment(file.name,"application/octet-stream",file.bytes())),"MIME difference imported");
        different(entry(file),entry(new Attachment(file.name,file.mimeType,new byte[]{1})),"Content difference imported");
        different(entry(file,empty),entry(empty,file),"Attachment order difference imported");
        Attachment hashA = new Attachment("same","text/plain",new byte[]{0,31}), hashB = new Attachment("same","text/plain",new byte[]{1,0});
        check(hashA.hashCode() == hashB.hashCode() && !hashA.equals(hashB),"Synthetic attachment hash collision");
        different(entry(hashA),entry(hashB),"Hash collision still compares all bytes");
        AttachmentTarget target = new AttachmentTarget(original,0,0);
        check(target.matches(restored),"File picker target survives decrypted reload");
        check(!target.matches(state(entry())),"File picker target rejects changed record");
        check(!target.matches(state()),"File picker target rejects removed account");
        check(!target.matches(state(entry(file),entry())),"File picker target rejects changed vault");
        reject(() -> new AttachmentTarget(original,1,0),"Invalid target account rejected");
        reject(() -> new AttachmentTarget(original,0,1),"Invalid target attachment rejected");
        check(PasswordPresentation.copyAll(entry(file),true).equals(PasswordPresentation.copyAll(entry(),true)),"Copy all remains text-only");
        check(ErrorMessages.resourceKey("Attachment exceeds 2 MiB").equals("attachment_too_large"),"Attachment failures localized");
        List<Otp.Account> large = new ArrayList<>();
        Otp.Account largeRecord = Otp.Account.passwordEntry("Large synthetic entry",new LoginDetails("","u","p","x".repeat(32768)));
        for(int i=0;i<257;i++) large.add(largeRecord);
        large.add(entry(file));
        reject(() -> VaultCodec.encodeForStorage(new VaultState(large,Collections.emptyList())),"Attachment vault must remain exportable under backup limit");
        check(original.accounts.get(0).login.attachments.size() == 1,"Rejected size budget leaves original state unchanged");
        System.out.println("PASS: "+count+" attachment checks.");
    }
}
