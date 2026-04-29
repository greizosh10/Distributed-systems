import java.io.Serializable;

/**
 * Represents metadata for a file, used during synchronization.
 */
public class FileMeta implements Serializable {
    public String relativePath;
    public long lastModified;

    /**
     * Constructs a new FileMeta object.
     *
     * @param relativePath The path of the file relative to the node's base directory.
     * @param lastModified The last modified timestamp of the file in milliseconds.
     */
    public FileMeta(String relativePath, long lastModified) {
        this.relativePath = relativePath;
        this.lastModified = lastModified;
    }

    @Override
    public String toString() {
        return "FileMeta{" +
               "relativePath='" + relativePath + '\'' +
               ", lastModified=" + lastModified +
               '}';
    }
}