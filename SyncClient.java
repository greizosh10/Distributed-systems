import java.net.Socket;
import java.io.*;
import java.nio.file.*;
import java.util.*;

public class SyncClient {

    public static void sync(String storagePath, String host, int port) {
        try (Socket socket = new Socket(host, port);
             ObjectOutputStream oos = new ObjectOutputStream(socket.getOutputStream());
             ObjectInputStream ois = new ObjectInputStream(socket.getInputStream())) {

            // جمع بيانات الملفات المحلية مع التواريخ
            List<FileMeta> localFilesMeta = new ArrayList<>();
            Files.walk(Paths.get(storagePath))
                .filter(Files::isRegularFile)
                .forEach(path -> {
                    try {
                        String relPath = Paths.get(storagePath).relativize(path).toString();
                        long lm = Files.getLastModifiedTime(path).toMillis();
                        localFilesMeta.add(new FileMeta(relPath, lm));
                    } catch (IOException e) {
                        e.printStackTrace();
                    }
                });

            // أرسل بيانات الملفات للـ server
            SyncRequest request = new SyncRequest(localFilesMeta);
            oos.writeObject(request);
            oos.flush();

            // استقبل قائمة الملفات التي يريد الـ server تحديثها من العميل (هي التي عند العميل أحدث)
            @SuppressWarnings("unchecked")
            List<FileMeta> filesToSend = (List<FileMeta>) ois.readObject();

            Map<String, byte[]> filesContent = new HashMap<>();
            for (FileMeta fm : filesToSend) {
                Path filePath = Paths.get(storagePath, fm.relativePath);
                byte[] content = Files.readAllBytes(filePath);
                filesContent.put(fm.relativePath, content);
            }

            // أرسل الملفات الجديدة أو المحدثة فقط
            oos.writeObject(filesContent);
            oos.flush();

            System.out.println("SyncClient: sent " + filesContent.size() + " files to " + host + ":" + port);

        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}
