package nhcm.jvmrtdp.attach;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.UUID;

/**
 * Stages an immutable copy for the JDK Attach provider.
 *
 * <p>The target JVM can keep its JAR open on Windows while agent classes are alive. Loading an
 * immutable, content-addressed staging copy prevents the target process from locking the user's
 * original JVMRTDP.jar.</p>
 */
public class AgentJarStager {
    private static final String DIRECTORY_NAME = "jvmrtdp-agent-jars";

    private AgentJarStager() {
    }

    public static Path stage(Path sourceJar) {
        Path source = sourceJar.toAbsolutePath().normalize();
        if (!Files.isRegularFile(source)) {
            throw new IllegalArgumentException("Agent JAR does not exist: " + source);
        }
        try {
            String hash = sha256(source);
            // A shared Unix /tmp is unsuitable for a predictable, reusable agent path.
            Path cache = java.io.File.separatorChar == '\\'
                    ? Paths.get(System.getProperty("java.io.tmpdir"))
                    : Paths.get(System.getProperty("user.home"), ".cache");
            Path directory = cache.resolve(DIRECTORY_NAME).resolve(hash);
            Path staged = directory.resolve("JVMRTDP-agent.jar");
            Files.createDirectories(directory);
            if (isExpected(staged, hash)) return staged;

            Path temporary = directory.resolve("JVMRTDP-agent-" + UUID.randomUUID() + ".tmp");
            try {
                Files.copy(source, temporary);
                if (!hash.equals(sha256(temporary))) throw new IOException("Source JAR changed while staging");
                moveIntoPlace(temporary, staged);
            } catch (IOException race) {
                Files.deleteIfExists(temporary);
                if (!isExpected(staged, hash)) throw race;
            }
            return staged;
        } catch (IOException exception) {
            throw new IllegalStateException("Cannot stage agent JAR: " + source, exception);
        }
    }

    private static void moveIntoPlace(Path source, Path target) throws IOException {
        try {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException ignored) {
            Files.move(source, target);
        }
    }

    private static boolean isExpected(Path file, String hash) throws IOException {
        return Files.isRegularFile(file, java.nio.file.LinkOption.NOFOLLOW_LINKS) && hash.equals(sha256(file));
    }

    private static String sha256(Path file) throws IOException {
        try (InputStream input = Files.newInputStream(file)) {
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            byte[] block = new byte[64 * 1024];
            for (int read; (read = input.read(block)) != -1;) sha.update(block, 0, read);
            byte[] digest = sha.digest();
            StringBuilder result = new StringBuilder(digest.length * 2);
            for (byte value : digest) result.append(String.format("%02x", value & 0xff));
            return result.toString();
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }
}
