package com.dprince.plex;

import java.io.File;
import java.io.IOException;

import javax.swing.JFrame;
import javax.swing.JOptionPane;

import com.dprince.plex.common.CommonUtilities;
import com.dprince.plex.movie.MovieRenamer;
import com.dprince.plex.shared.MediaInfoValidator;
import com.dprince.plex.tv.api.thetvdb.TheTvDbLookup;
import com.dprince.plex.tv.showIDCheck.ShowIDCheck;
import com.dprince.plex.tv.types.TvShow;
import com.dprince.plex.tv.utilities.ParseFileName;
import com.dprince.plex.tv.utilities.ParseNewlyDownloaded;
import com.dprince.plex.tv.utilities.TvShowUtilities;

public class PlexUtilities {

    public static void main(String[] args) throws InterruptedException, IOException {
        // args = new String[] { "parseFolder",
        // "foldername/swamp.thing.2024.s01e02.blah.mp4" };
        if (args.length <= 0) {
            System.out.println("No arguments provided.");
            System.exit(0);
        }

        if (args.length > 2) {
            final int timeToWait = Integer.parseInt(args[2]);
            Thread.sleep(timeToWait);
        }

        final String function = args[0];
        System.out.println("Function called: " + function);

        if (requiresMediaValidation(function)) {
            if (args.length < 2) {
                System.out.println("No file or folder argument provided.");
                System.exit(1);
            }
            validateMediaInput(args[1]);
        }

        switch (function) {
            case ("tvShowRename"):
                System.out.println("Renaming function called");
                final TvShow tvShow = ParseFileName.parseFileName(args[1], true, true);
                TvShowUtilities.moveEpisodeFile(tvShow);
                MetaData.editMetaData(tvShow.getDestinationFilepath(), tvShow.getEpisodeTitle());
                System.exit(0);
            case ("setMetaData"):
                final String message = "Enter metadata to set.";
                final Object[] params = {
                        message
                };
                final Object metaData = JOptionPane.showInputDialog(new JFrame(), params, "");
                MetaData.editMetaData(args[1], metaData.toString());
                return;
            case ("TvMetaDataEdit"):
                System.out.println("TvMetaDataEdit function called");
                final TvShow metaDataEditTvShow = ParseFileName.parseFileName(args[1], false,
                        false);
                MetaData.editMetaData(metaDataEditTvShow.getOriginalFilepath(),
                        metaDataEditTvShow.getEpisodeTitle());
                CommonUtilities.renameFile(metaDataEditTvShow.getOriginalFilepath(),
                        metaDataEditTvShow.getDestinationFilepath());
                return;
            case ("parseFolder"):
                System.out.println("Parser Folder");
                ParseNewlyDownloaded.parseFolder(args[1]);
                return;
            case ("extractTvFiles"):
                System.out.println("Extract TV Shows function called");
                TvShowUtilities.extractTvFiles();
                return;
            case ("renameMovieNoMove"):
                System.out.println("Rename movie function called");
                MovieRenamer.renameMovieFromFolder(args[1], false, false);
                return;
            case ("renameMovie"):
                System.out.println("Rename movie function called");
                MovieRenamer.renameMovieFromFolder(args[1], false, true);
                return;
            case ("renameKidsMovie"):
                System.out.println("Rename movie function called");
                MovieRenamer.renameMovieFromFolder(args[1], true, true);
                return;
            case ("showDataFile"):
                TheTvDbLookup.createShowDataJSONForShow(new File(args[1]), null);
                return;
            case ("setToTrue"):
                ShowIDCheck.setCorrectIDtoTrue(new File(args[1]));
                break;
            case ("writeCorrectShowData"):
                final Object result = JOptionPane.showInputDialog(new JFrame(),
                        "What is the showID?", "");
                TheTvDbLookup.createShowDataJSONForShow(new File(args[1]), result.toString());
                return;
            case ("refreshData"):
                ShowIDCheck.refreshData(args[1]);
                return;
            default:
                System.exit(0);
        }
    }

    private static boolean requiresMediaValidation(final String function) {
        return function.equals("tvShowRename") || function.equals("TvMetaDataEdit")
                || function.equals("parseFolder") || function.equals("renameMovieNoMove")
                || function.equals("renameMovie") || function.equals("renameKidsMovie");
    }

    private static void validateMediaInput(final String inputPath) throws IOException {
        final MediaInfoValidator validator = new MediaInfoValidator();
        for (final File mediaFile : MediaInfoValidator.findMediaFiles(new File(inputPath))) {
            final MediaInfoValidator.Result result = validator.validate(mediaFile);
            if (!result.isValid()) {
                final File renamedFile = MediaInfoValidator.renameInvalidFile(mediaFile);
                System.err.println("Media validation failed for " + mediaFile.getAbsolutePath()
                        + ": " + result.getReason() + ". MediaInfo output contained "
                        + result.getOutputCharacterCount() + " characters; renamed to "
                        + renamedFile.getAbsolutePath());
                System.exit(1);
            }
        }
    }
}
