package org.infosmid.event;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * Gives the Elasticsearch connector of Apache Pulsar, which Pulsar 5.0 does not ship. The
 * system property {@code pulsar.es.connector} names a local copy. Without it, the tests
 * download the file one time and keep it in the directory {@code ~/.cache}.
 */
final class PulsarElasticsearchConnector {

    static final String FILE = "pulsar-io-elastic-search-4.2.5.nar";

    private static final String PATH = "pulsar/pulsar-4.2.5/connectors/" + FILE;

    // The second address keeps a release that is no longer the current release.
    private static final String[] SOURCES = {
            "https://downloads.apache.org/" + PATH,
            "https://archive.apache.org/dist/" + PATH };

    // The value of the file with the suffix .sha512 that Apache publishes.
    private static final String SHA512 = "02e3967070faaa91b8d45a00ce95bea06efe9099e9a3a467"
            + "0c4ca49bed9412cef7e401cb845ff7505065f5c2496688b87458e9981d7a691e7c68e867279c981e";

    private PulsarElasticsearchConnector() {
    }

    static Path file() {
        var local = System.getProperty("pulsar.es.connector");
        if (local != null) {
            return Path.of(local);
        }
        var cached = Path.of(System.getProperty("user.home"), ".cache", "event-service-test",
                FILE);
        try {
            if (!Files.exists(cached)) {
                download(cached);
            }
            return cached;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void download(Path target) throws IOException {
        Files.createDirectories(target.getParent());
        var part = Files.createTempFile(target.getParent(), "download", ".part");
        IOException failure = null;
        for (String source : SOURCES) {
            try (InputStream in = URI.create(source).toURL().openStream()) {
                Files.copy(in, part, StandardCopyOption.REPLACE_EXISTING);
                var actual = sha512(part);
                if (!SHA512.equals(actual)) {
                    Files.delete(part);
                    throw new IllegalStateException("Wrong checksum for " + source);
                }
                Files.move(part, target, StandardCopyOption.REPLACE_EXISTING);
                return;
            } catch (IOException e) {
                failure = e;
            }
        }
        Files.deleteIfExists(part);
        throw new IOException("Cannot download " + FILE, failure);
    }

    private static String sha512(Path file) throws IOException {
        try {
            var digest = MessageDigest.getInstance("SHA-512");
            try (var in = new DigestInputStream(Files.newInputStream(file), digest)) {
                in.transferTo(java.io.OutputStream.nullOutputStream());
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
