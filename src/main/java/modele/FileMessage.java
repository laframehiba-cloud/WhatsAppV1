
package modele;

public class FileMessage extends Message {

    private String fileName;
    private String filePath;

    public FileMessage(int id, String content, User sender,
                       String fileName, String filePath) {

        super(id, content, sender);

        this.fileName = fileName;
        this.filePath = filePath;
    }

    public String getFileName() {
        return fileName;
    }

    public String getFilePath() {
        return filePath;
    }
}
