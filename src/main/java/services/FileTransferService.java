package services;

import modele.FileMessage;

import java.io.File;

public class FileTransferService {

    public void sendFile(FileMessage file) {

        File sourceFile = new File(file.getFilePath());

        if (!sourceFile.exists() || !sourceFile.isFile()) {
            throw new IllegalArgumentException("File does not exist.");
        }

        if (!sourceFile.canRead()) {
            throw new IllegalArgumentException("Cannot read this file.");
        }
    }

    public void receiveFile(FileMessage file) {

        File destinationFile = new File(file.getFilePath());

        File parentDirectory = destinationFile.getParentFile();

        if (parentDirectory == null || !parentDirectory.exists()) {
            throw new IllegalArgumentException("Destination directory does not exist.");
        }

        if (!parentDirectory.isDirectory()) {
            throw new IllegalArgumentException("Invalid destination directory.");
        }
    }
}