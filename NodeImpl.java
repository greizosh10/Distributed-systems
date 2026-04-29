import java.io.*;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.*;
import java.rmi.server.UnicastRemoteObject;
import java.rmi.RemoteException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.Collectors;

/**
 * Implementation of the Node remote interface.
 * Manages file storage and operations for a specific node,
 * and handles synchronization requests via a dedicated Socket server.
 */
public class NodeImpl extends UnicastRemoteObject implements NodeInterface {

    private final String nodeName;
    private final String basePath;
    private final ConcurrentHashMap<String, ReentrantLock> fileLocks = new ConcurrentHashMap<>();
    private final int syncPort;
    private ServerSocket syncServerSocket;

    /**
     * Constructs a new NodeImpl instance.
     * Initializes the node's base directory and starts its synchronization server.
     *
     * @param nodeName The unique name/ID of the node.
     * @throws RemoteException If an RMI-related error occurs during construction.
     */
    public NodeImpl(String nodeName) throws RemoteException {
        super();
        this.nodeName = nodeName;
        this.basePath = "storage_node_" + nodeName;
        this.syncPort = 12000 + Integer.parseInt(nodeName); // Unique sync port for each node
        initializeBaseDirectory();
        startSyncServer(); // Start the Socket server for synchronization
    }

    /**
     * Ensures the existence of the node's base storage directory.
     */
    private void initializeBaseDirectory() {
        try {
            Path baseDirPath = Paths.get(basePath);
            if (!Files.exists(baseDirPath)) {
                Files.createDirectories(baseDirPath);
                System.out.println("Created base directory for node " + nodeName + ": " + baseDirPath);
            }
        } catch (IOException e) {
            System.err.println("Error initializing base directory for node " + nodeName + ": " + e.getMessage());
            e.printStackTrace();
        }
    }

    /**
     * Ensures that a department directory exists within the node's base path.
     * Creates it if it doesn't exist.
     *
     * @param department The name of the department.
     * @return The Path object representing the department directory.
     * @throws IOException If an I/O error occurs during directory creation.
     */
    private Path ensureDepartmentPath(String department) throws IOException {
        Path departmentPath = Paths.get(basePath, department);
        if (!Files.exists(departmentPath)) {
            Files.createDirectories(departmentPath);
            System.out.println("Created directory: " + departmentPath + " on node " + nodeName);
        }
        return departmentPath;
    }

    /**
     * Gets or creates a ReentrantLock for a given file path.
     * Used to ensure atomic file operations.
     *
     * @param relativePath The relative path of the file to get a lock for.
     * @return The ReentrantLock associated with the file.
     */
    private ReentrantLock getFileLock(String relativePath) {
        return fileLocks.computeIfAbsent(relativePath, k -> new ReentrantLock());
    }

    @Override
    public boolean createDepartment(String department) throws RemoteException {
        try {
            ensureDepartmentPath(department);
            return true;
        } catch (IOException e) {
            System.err.println("Error creating department " + department + " on node " + nodeName + ": " + e.getMessage());
            e.printStackTrace();
            throw new RemoteException("Error creating department", e);
        }
    }

    @Override
    public boolean addFile(String department, String filename, String content) throws RemoteException {
        String relativePath = department + "/" + filename;
        ReentrantLock lock = getFileLock(relativePath);
        lock.lock(); // Acquire the lock
        try {
            Path departmentPath = ensureDepartmentPath(department);
            Path file = departmentPath.resolve(filename);
            if (Files.exists(file)) {
                System.out.println("File " + filename + " already exists in " + department + " on node " + nodeName + ". Add operation failed.");
                return false;
            }
            Files.writeString(file, content);
            System.out.println("File added: " + filename + " in " + department + " on node " + nodeName);
            return true;
        } catch (IOException e) {
            System.err.println("Error adding file " + filename + " in " + department + " on node " + nodeName + ": " + e.getMessage());
            e.printStackTrace();
            throw new RemoteException("Error adding file", e);
        } finally {
            lock.unlock(); // Release the lock
        }
    }

    @Override
    public boolean deleteFile(String department, String filename) throws RemoteException {
        String relativePath = department + "/" + filename;
        ReentrantLock lock = getFileLock(relativePath);
        lock.lock();
        try {
            Path departmentPath = ensureDepartmentPath(department);
            Path file = departmentPath.resolve(filename);
            boolean deleted = Files.deleteIfExists(file);
            if (deleted) {
                System.out.println("File deleted: " + filename + " from " + department + " on node " + nodeName);
            } else {
                System.out.println("File " + filename + " not found in " + department + " on node " + nodeName + ". Delete operation failed.");
            }
            return deleted;
        } catch (IOException e) {
            System.err.println("Error deleting file " + filename + " in " + department + " on node " + nodeName + ": " + e.getMessage());
            e.printStackTrace();
            throw new RemoteException("Error deleting file", e);
        } finally {
            lock.unlock();
        }
    }

    @Override
    public boolean modifyFile(String department, String filename, String content) throws RemoteException {
        String relativePath = department + "/" + filename;
        ReentrantLock lock = getFileLock(relativePath);
        lock.lock();
        try {
            Path departmentPath = ensureDepartmentPath(department);
            Path file = departmentPath.resolve(filename);
            if (!Files.exists(file)) {
                System.out.println("File " + filename + " not found in " + department + " on node " + nodeName + ". Modify operation failed.");
                return false;
            }
            Files.writeString(file, content);
            System.out.println("File modified: " + filename + " in " + department + " on node " + nodeName);
            return true;
        } catch (IOException e) {
            System.err.println("Error modifying file " + filename + " in " + department + " on node " + nodeName + ": " + e.getMessage());
            e.printStackTrace();
            throw new RemoteException("Error modifying file", e);
        } finally {
            lock.unlock();
        }
    }

    /**
     * Retrieves metadata for all files on this node for synchronization purposes.
     * This method is called internally via Socket communication.
     *
     * @return A list of FileMeta objects.
     * @throws IOException If an I/O error occurs during file traversal.
     */
    public List<FileMeta> getFilesMetaForSync() throws IOException {
        List<FileMeta> filesMeta = new ArrayList<>();
        try {
            Files.walk(Paths.get(basePath))
                .filter(Files::isRegularFile)
                .forEach(path -> {
                    try {
                        String relPath = Paths.get(basePath).relativize(path).toString();
                        long lm = Files.getLastModifiedTime(path).toMillis();
                        filesMeta.add(new FileMeta(relPath, lm));
                    } catch (IOException e) {
                        System.err.println("Node " + nodeName + ": Error getting file metadata for " + path + ": " + e.getMessage());
                    }
                });
        } catch (IOException e) {
            System.err.println("Node " + nodeName + ": Error walking file tree for synchronization: " + e.getMessage());
            throw e;
        }
        return filesMeta;
    }

    /**
     * Retrieves the content of a file for synchronization purposes.
     * This method is called internally via Socket communication.
     *
     * @param relativePath The relative path of the file to retrieve.
     * @return The file content as a byte array, or null if the file is not found.
     * @throws IOException If an I/O error occurs during file reading.
     */
    public byte[] requestFileForSync(String relativePath) throws IOException {
        ReentrantLock lock = getFileLock(relativePath);
        lock.lock();
        try {
            Path filePath = Paths.get(basePath, relativePath);
            if (Files.exists(filePath) && Files.isRegularFile(filePath)) {
                return Files.readAllBytes(filePath);
            } else {
                System.err.println("Node " + nodeName + ": File not found or not a regular file for request: " + relativePath);
                return null;
            }
        } catch (IOException e) {
            System.err.println("Node " + nodeName + ": Error requesting file " + relativePath + ": " + e.getMessage());
            throw e;
        } finally {
            lock.unlock();
        }
    }

    /**
     * Receives and saves file content for synchronization purposes.
     * This method is called internally via Socket communication.
     *
     * @param relativePath The relative path where the file should be saved.
     * @param content The content of the file as a byte array.
     * @return true if the file was successfully received and saved.
     * @throws IOException If an I/O error occurs during file writing or directory creation.
     */
    public boolean receiveFileForSync(String relativePath, byte[] content) throws IOException {
        ReentrantLock lock = getFileLock(relativePath);
        lock.lock();
        try {
            Path filePath = Paths.get(basePath, relativePath);
            Files.createDirectories(filePath.getParent()); // Ensure parent directories exist
            Files.write(filePath, content);
            System.out.println("Node " + nodeName + ": Received and saved file: " + relativePath + " via Socket.");
            return true;
        } catch (IOException e) {
            System.err.println("Node " + nodeName + ": Error receiving file " + relativePath + ": " + e.getMessage());
            throw e;
        } finally {
            lock.unlock();
        }
    }

    /**
     * Starts a dedicated Socket server for handling synchronization requests from the Coordinator.
     */
    private void startSyncServer() {
        new Thread(() -> {
            try {
                syncServerSocket = new ServerSocket(syncPort);
                System.out.println("Node " + nodeName + " Sync Server listening on port " + syncPort);
                while (!Thread.currentThread().isInterrupted()) {
                    Socket clientSocket = syncServerSocket.accept(); // Accept new connection
                    // Pass 'this' (the current NodeImpl instance) to the handler
                    new Thread(new SyncRequestHandler(clientSocket, this)).start(); // <--- التغيير هنا
                }
            } catch (IOException e) {
                if (syncServerSocket != null && !syncServerSocket.isClosed()) {
                    System.err.println("Node " + nodeName + " Sync Server error: " + e.getMessage());
                    e.printStackTrace();
                }
            } finally {
                try {
                    if (syncServerSocket != null && !syncServerSocket.isClosed()) {
                        syncServerSocket.close();
                    }
                } catch (IOException e) {
                    System.err.println("Error closing sync server socket for node " + nodeName + ": " + e.getMessage());
                }
            }
        }, "NodeSyncServer-" + nodeName).start();
    }

    /**
     * Inner static class to handle individual synchronization requests via Socket.
     * Needs a reference to the parent NodeImpl instance to call its methods.
     */
    private static class SyncRequestHandler implements Runnable { // <--- أضف static هنا
        private final Socket clientSocket;
        private final NodeImpl parentNode; // <--- حقل جديد لتخزين مرجع إلى NodeImpl
        private final String nodeName; // احتفظ باسم العقدة لرسائل السجل

        public SyncRequestHandler(Socket clientSocket, NodeImpl parentNode) { // <--- مُنشئ مُعدّل
            this.clientSocket = clientSocket;
            this.parentNode = parentNode;
            this.nodeName = parentNode.nodeName; // احصل على اسم العقدة من المثيل الأصلي
        }

        @Override
        public void run() {
            try (ObjectInputStream in = new ObjectInputStream(clientSocket.getInputStream());
                 ObjectOutputStream out = new ObjectOutputStream(clientSocket.getOutputStream())) {

                String command = (String) in.readObject(); // Read command

                if (command.equals("GET_FILES_META")) {
                    List<FileMeta> metaData = parentNode.getFilesMetaForSync();
                    out.writeObject(metaData);
                    out.flush();
                } else if (command.startsWith("REQUEST_FILE:")) {
                    String relativePath = command.substring("REQUEST_FILE:".length());
                    byte[] fileContent = parentNode.requestFileForSync(relativePath);
                    out.writeObject(fileContent);
                    out.flush();
                } else if (command.startsWith("RECEIVE_FILE:")) {
                    String relativePath = command.substring("RECEIVE_FILE:".length());
                    byte[] content = (byte[]) in.readObject();
                    boolean success = parentNode.receiveFileForSync(relativePath, content);
                    out.writeObject(success);
                    out.flush();
                } else {
                    System.err.println("Node " + nodeName + ": Unknown sync command: " + command);
                    out.writeObject(false); // Send false for unknown command
                    out.flush();
                }

            } catch (IOException | ClassNotFoundException e) { // Catch ClassNotFoundException here
                System.err.println("Node " + nodeName + " Sync Request Handler error: " + e.getMessage());
                // e.printStackTrace(); // Keep this for debugging if needed
            } finally {
                try {
                    clientSocket.close();
                } catch (IOException e) {
                    System.err.println("Error closing client socket in Node " + nodeName + ": " + e.getMessage());
                }
            }
        }
    }
}