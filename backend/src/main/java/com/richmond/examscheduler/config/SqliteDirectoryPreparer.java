package com.richmond.examscheduler.config;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.env.ConfigurableEnvironment;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;

/**
 * Creates the directory the SQLite database file lives in, before anything tries
 * to open it.
 *
 * <p>The driver does not do this itself: pointed at {@code ./data/app.db} with no
 * {@code data} directory, it fails with {@code path to '...' does not exist} and
 * the application never starts. That is a poor first run for a project whose
 * whole storage story is "one file beside the app", so the directory is made
 * here rather than documented as a prerequisite.
 *
 * <p>This runs as an {@link EnvironmentPostProcessor} -- before the context, and
 * therefore before the datasource -- so it sees the URL whichever way it was
 * set: the default in {@code application.yaml}, the {@code EXAM_SCHEDULER_DB}
 * environment variable, or {@code --spring.datasource.url} on the command line.
 */
public class SqliteDirectoryPreparer implements EnvironmentPostProcessor {

    private static final String SQLITE_PREFIX = "jdbc:sqlite:";

    /** In-memory databases name no file; SQLite spells them these two ways. */
    private static final String IN_MEMORY = ":memory:";

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        String url = environment.getProperty("spring.datasource.url");
        if (url == null || !url.startsWith(SQLITE_PREFIX)) {
            return;
        }
        String file = url.substring(SQLITE_PREFIX.length());

        // Connection parameters ride on the URL as a query string.
        int query = file.indexOf('?');
        if (query >= 0) {
            file = file.substring(0, query);
        }
        if (file.isBlank() || file.startsWith(IN_MEMORY) || file.startsWith("file::memory:")) {
            return;
        }
        try {
            Path parent = Path.of(file).toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
        } catch (InvalidPathException | IOException e) {
            // Let the driver produce the real error; it says more than we could,
            // and a database somewhere unwritable is not ours to resolve.
        }
    }
}
