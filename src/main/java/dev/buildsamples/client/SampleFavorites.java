package dev.buildsamples.client;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import net.minecraft.resources.Identifier;

final class SampleFavorites {
    private final Path file;
    private Set<Identifier> ids;

    SampleFavorites(Path file) {
        this.file = file;
    }

    boolean contains(Identifier id) throws IOException {
        load();
        return ids.contains(id);
    }

    void toggle(Identifier id) throws IOException {
        load();
        var updated = new HashSet<>(ids);
        if (!updated.remove(id)) {
            updated.add(id);
        }
        var parent = file.toAbsolutePath().getParent();
        Files.createDirectories(parent);
        var temporary = Files.createTempFile(parent, "favorites-", ".tmp");
        try {
            Files.write(temporary, updated.stream().sorted().map(Identifier::toString).toList());
            try {
                Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
            }
            ids = updated;
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private void load() throws IOException {
        if (ids == null) {
            var loaded = new HashSet<Identifier>();
            if (!Files.notExists(file)) {
                Files.readAllLines(file).stream().map(Identifier::tryParse)
                        .filter(Objects::nonNull).filter(id -> !id.getPath().isEmpty()).forEach(loaded::add);
            }
            ids = loaded;
        }
    }
}
