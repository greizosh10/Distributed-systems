import java.io.Serializable;
import java.util.Map;
import java.util.List;

public class SyncRequest implements Serializable {
    public List<FileMeta> filesMeta;  // ملفات المرسل مع التواريخ
    public Map<String, byte[]> filesContent; // الملفات التي سيتم إرسالها (new or updated)

    public SyncRequest(List<FileMeta> filesMeta) {
        this.filesMeta = filesMeta;
    }
}