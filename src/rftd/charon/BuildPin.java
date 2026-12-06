package rftd.charon;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.JarURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * The build check: Charon patches nothing unless the game it is running in is a build we
 * have checked.
 *
 * A "build" is the exact game jar the server loads, identified by its SHA-256. Any game
 * update, hotfix or file verify that changes the jar changes the hash, so Charon stays off
 * until a Charon release lists the new hash in approved-builds.txt (inside Charon.jar).
 * Approving a build is a release step on purpose: it is the moment we re-check every patch
 * against the new game code.
 *
 * Runs in premain, before any game class is loaded, so it reads the jar as a file and never
 * touches game classes.
 */
final class BuildPin {
    static final String APPROVED_RESOURCE = "approved-builds.txt";
    private static final String PROBE_CLASS = "zombie/core/Core.class";

    private BuildPin() {}

    /** What the check found. {@code label} is the approved build's name, or null. */
    record Result(boolean approved, String label, String sha256, String gameJar, String reason) {}

    static Result check() {
        Path jar;
        try {
            jar = locateGameJar();
        } catch (Exception failure) {
            return new Result(false, null, null, null, "could not find the game jar: " + failure);
        }
        String sha;
        try {
            sha = sha256(jar);
        } catch (IOException failure) {
            return new Result(false, null, null, jar.toString(), "could not read the game jar: " + failure);
        }
        Map<String, String> approved;
        try {
            approved = readApproved(BuildPin.class.getClassLoader().getResourceAsStream(APPROVED_RESOURCE));
        } catch (IOException failure) {
            return new Result(false, null, sha, jar.toString(), "could not read the approved list: " + failure);
        }
        String label = approved.get(sha);
        if (label == null) {
            return new Result(false, null, sha, jar.toString(),
                    "game build not approved (" + approved.size() + " approved build(s) in this Charon)");
        }
        return new Result(true, label, sha, jar.toString(), null);
    }

    /** The jar the JVM will load game classes from, found through one of its class files. */
    static Path locateGameJar() throws Exception {
        URL url = ClassLoader.getSystemResource(PROBE_CLASS);
        if (url == null) {
            throw new IllegalStateException(PROBE_CLASS + " is not on the class path");
        }
        if (!"jar".equals(url.getProtocol())) {
            throw new IllegalStateException("game classes are not in a jar: " + url);
        }
        JarURLConnection connection = (JarURLConnection) url.openConnection();
        return Path.of(connection.getJarFileURL().toURI());
    }

    static String sha256(Path file) throws IOException {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("every Java runtime has SHA-256", impossible);
        }
        try (InputStream in = Files.newInputStream(file)) {
            byte[] buffer = new byte[1 << 16];
            for (int read; (read = in.read(buffer)) > 0; ) {
                digest.update(buffer, 0, read);
            }
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    /**
     * Format, one build per line: {@code <sha256> <label>}. {@code #} starts a comment.
     * Lines that don't start with a 64-digit hex hash are ignored.
     */
    static Map<String, String> readApproved(InputStream in) throws IOException {
        Map<String, String> approved = new LinkedHashMap<>();
        if (in == null) {
            return approved;
        }
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            for (String line; (line = reader.readLine()) != null; ) {
                String text = line.replaceAll("#.*", "").trim();
                String[] parts = text.split("\\s+", 2);
                if (parts[0].matches("[0-9a-fA-F]{64}")) {
                    approved.put(parts[0].toLowerCase(Locale.ROOT), parts.length > 1 ? parts[1] : "");
                }
            }
        }
        return approved;
    }
}
