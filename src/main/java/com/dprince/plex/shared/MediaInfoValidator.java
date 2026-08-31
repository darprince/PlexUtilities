package com.dprince.plex.shared;

import static com.dprince.plex.settings.PlexSettings.FILES_TO_IGNORE;
import static com.dprince.plex.settings.PlexSettings.INVALID_MEDIA_FILE_SUFFIX;
import static com.dprince.plex.settings.PlexSettings.MEDIA_INFO_LOCATION;
import static com.dprince.plex.settings.PlexSettings.MEDIA_INFO_MINIMUM_OUTPUT_CHARACTERS;
import static com.dprince.plex.settings.PlexSettings.MEDIA_INFO_TIMEOUT_MILLIS;
import static com.dprince.plex.settings.PlexSettings.VIDEO_FILES;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * Validates media by measuring the character count emitted by MediaInfo.exe.
 */
public class MediaInfoValidator {

    private final String mediaInfoExecutable;
    private final int minimumOutputCharacters;
    private final long timeoutMillis;
    private final MediaInfoRunner runner;

    public MediaInfoValidator() {
        this(MEDIA_INFO_LOCATION, MEDIA_INFO_MINIMUM_OUTPUT_CHARACTERS, MEDIA_INFO_TIMEOUT_MILLIS,
                new ProcessBuilderMediaInfoRunner());
    }

    MediaInfoValidator(final String mediaInfoExecutable, final int minimumOutputCharacters,
            final long timeoutMillis, final MediaInfoRunner runner) {
        this.mediaInfoExecutable = mediaInfoExecutable;
        this.minimumOutputCharacters = minimumOutputCharacters;
        this.timeoutMillis = timeoutMillis;
        this.runner = runner;
    }

    public Result validate(final File mediaFile) {
        if (!mediaFile.isFile()) {
            return Result.invalid("not a regular file", 0);
        }

        try {
            final CommandResult commandResult = runner.run(mediaInfoExecutable, mediaFile,
                    timeoutMillis);
            final int outputCharacterCount = commandResult.output.length();
            if (commandResult.timedOut) {
                return Result.invalid("MediaInfo timed out", outputCharacterCount);
            }
            if (commandResult.exitCode != 0) {
                return Result.invalid("MediaInfo exited with code " + commandResult.exitCode,
                        outputCharacterCount);
            }
            if (outputCharacterCount < minimumOutputCharacters) {
                return Result.invalid("MediaInfo output was below the "
                        + minimumOutputCharacters + " character threshold", outputCharacterCount);
            }
            return Result.valid(outputCharacterCount);
        } catch (final IOException e) {
            return Result.invalid("MediaInfo could not be started: " + e.getMessage(), 0);
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
            return Result.invalid("MediaInfo validation was interrupted", 0);
        }
    }

    /** Returns the media file itself, or all relevant files beneath a folder. */
    public static List<File> findMediaFiles(final File input) throws IOException {
        final List<File> mediaFiles = new ArrayList<>();
        if (input.isFile()) {
            mediaFiles.add(input);
            return mediaFiles;
        }
        if (!input.isDirectory()) {
            return mediaFiles;
        }
        try (Stream<Path> paths = Files.walk(input.toPath())) {
            paths.filter(Files::isRegularFile).map(Path::toFile)
                    .filter(MediaInfoValidator::isRelevantVideoFile).forEach(mediaFiles::add);
        }
        return mediaFiles;
    }

    private static boolean isRelevantVideoFile(final File file) {
        final String filename = file.getName().toLowerCase();
        final int extensionIndex = filename.lastIndexOf('.');
        if (extensionIndex < 0 || !filename.substring(extensionIndex + 1).matches(VIDEO_FILES)) {
            return false;
        }
        return !filename.matches(FILES_TO_IGNORE) && !filename.contains("sample");
    }

    /** Renames movie.mkv to movie.invalid.mkv without replacing an existing file. */
    public static File renameInvalidFile(final File mediaFile) throws IOException {
        final String name = mediaFile.getName();
        final int extensionIndex = name.lastIndexOf('.');
        final String invalidName = extensionIndex > 0
                ? name.substring(0, extensionIndex) + INVALID_MEDIA_FILE_SUFFIX
                        + name.substring(extensionIndex)
                : name + INVALID_MEDIA_FILE_SUFFIX;
        final File invalidFile = new File(mediaFile.getParentFile(), invalidName);
        Files.move(mediaFile.toPath(), invalidFile.toPath());
        return invalidFile;
    }

    interface MediaInfoRunner {
        CommandResult run(String executable, File mediaFile, long timeoutMillis)
                throws IOException, InterruptedException;
    }

    static final class CommandResult {
        private final int exitCode;
        private final String output;
        private final boolean timedOut;

        CommandResult(final int exitCode, final String output, final boolean timedOut) {
            this.exitCode = exitCode;
            this.output = output;
            this.timedOut = timedOut;
        }
    }

    public static final class Result {
        private final boolean valid;
        private final String reason;
        private final int outputCharacterCount;

        private Result(final boolean valid, final String reason, final int outputCharacterCount) {
            this.valid = valid;
            this.reason = reason;
            this.outputCharacterCount = outputCharacterCount;
        }

        static Result valid(final int outputCharacterCount) {
            return new Result(true, "valid", outputCharacterCount);
        }

        static Result invalid(final String reason, final int outputCharacterCount) {
            return new Result(false, reason, outputCharacterCount);
        }

        public boolean isValid() {
            return valid;
        }

        public String getReason() {
            return reason;
        }

        public int getOutputCharacterCount() {
            return outputCharacterCount;
        }
    }

    private static final class ProcessBuilderMediaInfoRunner implements MediaInfoRunner {
        @Override
        public CommandResult run(final String executable, final File mediaFile,
                final long timeoutMillis) throws IOException, InterruptedException {
            final Process process = new ProcessBuilder(executable, mediaFile.getAbsolutePath())
                    .redirectErrorStream(true).start();
            final ExecutorService executor = Executors.newSingleThreadExecutor();
            try {
                final Future<String> output = executor.submit(new StreamReader(process.getInputStream()));
                final boolean finished = process.waitFor(timeoutMillis, TimeUnit.MILLISECONDS);
                if (!finished) {
                    process.destroyForcibly();
                    process.waitFor();
                }
                try {
                    return new CommandResult(finished ? process.exitValue() : -1, output.get(),
                            !finished);
                } catch (final ExecutionException e) {
                    throw new IOException("Could not read MediaInfo output", e.getCause());
                }
            } finally {
                executor.shutdownNow();
            }
        }
    }

    private static final class StreamReader implements Callable<String> {
        private final InputStream input;

        private StreamReader(final InputStream input) {
            this.input = input;
        }

        @Override
        public String call() throws IOException {
            try (InputStream stream = input; ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                final byte[] buffer = new byte[4096];
                int bytesRead;
                while ((bytesRead = stream.read(buffer)) != -1) {
                    output.write(buffer, 0, bytesRead);
                }
                return new String(output.toByteArray(), StandardCharsets.UTF_8);
            }
        }
    }
}
