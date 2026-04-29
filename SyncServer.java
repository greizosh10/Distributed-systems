import java.net.ServerSocket;
import java.net.Socket;
import java.io.*;
import java.nio.file.*;
import java.util.*;

public class SyncServer implements Runnable {
    private int port;
    private String storagePath;

    public SyncServer(int port, String storagePath) {
        this.port = port;
        this.storagePath = storagePath;
    }

    @Override
    public void run() {
        try (ServerSocket serverSocket = new ServerSocket(port)) {
            System.out.println("SyncServer listening on port " + port);
            while (true) {
                try (Socket socket = serverSocket.accept();
                     ObjectInputStream ois = new ObjectInputStream(socket.getInputStream());
                     ObjectOutputStream oos = new ObjectOutputStream(socket.getOutputStream())) {

                    SyncRequest request = (SyncRequest) ois.readObject();

                    // جمع ملفات العقدة المحلية مع تواريخها
                    Map<String, Long> localFilesMap = new HashMap<>();
                    Files.walk(Paths.get(storagePath))
                        .filter(Files::isRegularFile)
                        .forEach(path -> {
                            try {
                                String relPath = Paths.get(storagePath).relativize(path).toString();
                                long lm = Files.getLastModifiedTime(path).toMillis();
                                localFilesMap.put(relPath, lm);
                            } catch (IOException e) {
                                e.printStackTrace();
                            }
                        });

                    // تحديد الملفات التي يحتاجها العميل (أي الملفات التي العقدة المحلية أحدث منها)
                    List<FileMeta> filesToRequestFromClient = new ArrayList<>();
                    for (Map.Entry<String, Long> entry : localFilesMap.entrySet()) {
                        boolean clientHasNewer = false;
                        for (FileMeta fm : request.filesMeta) {
                            if (fm.relativePath.equals(entry.getKey()) && fm.lastModified >= entry.getValue()) {
                                clientHasNewer = true;
                                break;
                            }
                        }
                        if (!clientHasNewer) {
                            filesToRequestFromClient.add(new FileMeta(entry.getKey(), entry.getValue()));
                        }
                    }

                    // إرسال قائمة الملفات التي يريد الـ server تحديثها
                    oos.writeObject(filesToRequestFromClient);
                    oos.flush();

                    // استقبال ملفات جديدة أو محدثة من العميل
                    @SuppressWarnings("unchecked")
                    Map<String, byte[]> filesContent = (Map<String, byte[]>) ois.readObject();

                    for (Map.Entry<String, byte[]> entry : filesContent.entrySet()) {
                        Path filePath = Paths.get(storagePath, entry.getKey());
                        Files.createDirectories(filePath.getParent());
                        Files.write(filePath, entry.getValue());
                        System.out.println("Updated file: " + filePath);
                    }

                    System.out.println("Synchronization complete on port " + port);
                } catch (Exception e) {
                    e.printStackTrace();
                }
            }
        } catch (IOException e) {
            e.printStackTrace();
        }
    }
}
