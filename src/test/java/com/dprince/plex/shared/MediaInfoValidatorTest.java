package com.dprince.plex.shared;

import static org.hamcrest.CoreMatchers.containsString;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThat;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.Test;

public class MediaInfoValidatorTest {

    @Test
    public void validatesOutputAtOrAboveThreshold() throws Exception {
        final File file = Files.createTempFile("media-info", ".mkv").toFile();
        final MediaInfoValidator validator = validatorFor(new MediaInfoValidator.CommandResult(0,
                "1234567890", false));

        assertTrue(validator.validate(file).isValid());
    }

    @Test
    public void rejectsShortOutputAndReportsItsSize() throws Exception {
        final File file = Files.createTempFile("media-info", ".mkv").toFile();
        final MediaInfoValidator validator = validatorFor(new MediaInfoValidator.CommandResult(0,
                "short", false));

        final MediaInfoValidator.Result result = validator.validate(file);

        assertFalse(result.isValid());
        assertThat(result.getReason(), containsString("below"));
        assertTrue(result.getOutputCharacterCount() == 5);
    }

    @Test
    public void rejectsMediaInfoExecutionFailuresRegardlessOfOutputSize() throws Exception {
        final File file = Files.createTempFile("media-info", ".mkv").toFile();
        final MediaInfoValidator validator = validatorFor(new MediaInfoValidator.CommandResult(1,
                "this output is deliberately longer than the threshold", false));

        final MediaInfoValidator.Result result = validator.validate(file);

        assertFalse(result.isValid());
        assertThat(result.getReason(), containsString("exited with code 1"));
    }

    @Test
    public void renamesInvalidFileBeforeItsExtension() throws Exception {
        final Path folder = Files.createTempDirectory("media-info");
        final File source = Files.write(folder.resolve("broken.mkv"), "bad".getBytes(StandardCharsets.UTF_8))
                .toFile();

        final File invalid = MediaInfoValidator.renameInvalidFile(source);

        assertFalse(source.exists());
        assertTrue(invalid.exists());
        assertThat(invalid.getName(), containsString("broken.invalid.mkv"));
    }

    private static MediaInfoValidator validatorFor(final MediaInfoValidator.CommandResult commandResult) {
        return new MediaInfoValidator("ignored", 10, 1000,
                new MediaInfoValidator.MediaInfoRunner() {
                    @Override
                    public MediaInfoValidator.CommandResult run(final String executable,
                            final File mediaFile, final long timeoutMillis) {
                        return commandResult;
                    }
                });
    }
}
