package diff;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;

/** Check the whole destination set before writing. Force never authorizes editing inputs. */
final class Outputs {
    static void check(Collection<Path> inputs, List<Path> outputs, boolean force) throws IOException {
        var seen = new ArrayList<>(inputs);
        for (Path file : outputs) {
            Files.createDirectories(file.toAbsolutePath().getParent());
            Path target = file.toAbsolutePath().getParent().toRealPath().resolve(file.getFileName());
            if (Files.isSymbolicLink(file) || Files.exists(file) && !Files.isRegularFile(file))
                throw new IOException("Expected a regular output file: " + file);
            for (Path other : seen) {
                if (target.equals(other.toAbsolutePath().normalize()) ||
                        Files.exists(file) && Files.exists(other) && Files.isSameFile(file, other))
                    throw new IOException("Overlapping paths: " + file + " and " + other);
            }
            if (!force && Files.exists(file))
                throw new FileAlreadyExistsException(file + " exists. Choose a new path or use --force");
            seen.add(target);
        }
    }

    // Stage the complete contents next to the target so a failed write leaves it intact.
    static void save(Path file, String content, boolean force) throws IOException {
        Path temp = Files.createTempFile(file.toAbsolutePath().getParent(), ".diffwitness-", ".tmp");
        try {
            Files.writeString(temp, content);
            if (force) Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
            else Files.move(temp, file);
        } finally {
            Files.deleteIfExists(temp);
        }
    }
}
