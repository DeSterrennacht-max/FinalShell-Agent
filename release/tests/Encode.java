import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Random;
import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.DESKeySpec;

/** Test fixture only. Writes a throwaway password the way the client stores one in a connection file. */
public final class Encode {
    static byte[] key(byte[] head) throws Exception {
        long seed = 3680984568597093857L / new Random(head[5]).nextInt(127);
        Random first = new Random(seed);
        for (int i = 0; i < head[0]; i++) first.nextLong();
        Random second = new Random(first.nextLong());
        long[] parts = {head[4], second.nextLong(), head[7], head[3], second.nextLong(), head[1], first.nextLong(), head[2]};
        var bytes = new ByteArrayOutputStream();
        try (var out = new DataOutputStream(bytes)) { for (long part : parts) out.writeLong(part); }
        return MessageDigest.getInstance("MD5").digest(bytes.toByteArray());
    }
    public static void main(String[] args) throws Exception {
        byte[] head = {3, 11, 7, 5, 13, 17, 19, 23};
        while (new Random(head[5]).nextInt(127) == 0) head[5]++;
        Cipher des = Cipher.getInstance("DES");
        des.init(Cipher.ENCRYPT_MODE, SecretKeyFactory.getInstance("DES").generateSecret(new DESKeySpec(key(head))), new SecureRandom());
        byte[] body = des.doFinal(args[0].getBytes("UTF-8"));
        byte[] all = new byte[head.length + body.length];
        System.arraycopy(head, 0, all, 0, head.length);
        System.arraycopy(body, 0, all, head.length, body.length);
        System.out.print(Base64.getEncoder().encodeToString(all));
    }
}
