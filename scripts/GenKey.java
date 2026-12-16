import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPairGenerator;

/** Writes a PKCS#8 DER RSA key for the Connect IQ compiler. */
public class GenKey {
    public static void main(String[] args) throws Exception {
        var generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(4096);
        Files.write(Path.of(args[0]), generator.generateKeyPair().getPrivate().getEncoded());
    }
}
