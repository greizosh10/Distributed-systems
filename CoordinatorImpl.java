import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.rmi.RemoteException;
import java.rmi.server.UnicastRemoteObject;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.net.Socket;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * Implementation of the Coordinator remote interface.
 * Manages employee records, distributes file operations to nodes,
 * and handles node registration and synchronization.
 */
public class CoordinatorImpl extends UnicastRemoteObject implements Coordinator {

    private final Map<String, List<EmployeeRecord>> departmentEmployees = new HashMap<>();
    private final Map<String, NodeInterface> nodes = new ConcurrentHashMap<>();
    private final Map<String, Integer> nodeSyncPorts = new ConcurrentHashMap<>();
    private final Set<String> validOperations = Set.of("add", "delete", "modify");

    private static final String COORDINATOR_FILES_DIR = "coordinator_data";
    private final ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(1);

    private int nextNodeIndex = 0;
    private final List<String> nodeNamesList = Collections.synchronizedList(new ArrayList<>());

    private static final int MAX_OPERATION_RETRIES = 3; // Max retries for file operations on nodes
    private static final long RETRY_DELAY_MS = 200; // Delay between retries in milliseconds

    /**
     * Constructs a new CoordinatorImpl instance.
     * Initializes department data, creates the coordinator data directory,
     * and loads existing employee records.
     *
     * @throws RemoteException If an RMI-related error occurs during construction.
     */
    protected CoordinatorImpl() throws RemoteException {
        super();
        departmentEmployees.put("QA", new ArrayList<>());
        departmentEmployees.put("Development", new ArrayList<>());
        departmentEmployees.put("Design", new ArrayList<>());
        initializeCoordinatorDataDir();
        loadEmployeesFromFiles();
    }

    /**
     * Ensures the existence of the coordinator data directory.
     */
    private void initializeCoordinatorDataDir() {
        try {
            Path coordinatorDirPath = Paths.get(COORDINATOR_FILES_DIR);
            if (!Files.exists(coordinatorDirPath)) {
                Files.createDirectories(coordinatorDirPath);
                System.out.println("Created coordinator data directory: " + coordinatorDirPath);
            }
        } catch (IOException e) {
            System.err.println("Error initializing coordinator data directory: " + e.getMessage());
            e.printStackTrace();
        }
    }

    /**
     * Loads employee records from department-specific text files.
     * Each line in the file represents an employee record.
     */
    private void loadEmployeesFromFiles() {
        System.out.println("Loading employee data from files...");
        for (String department : departmentEmployees.keySet()) {
            List<EmployeeRecord> list = departmentEmployees.get(department);
            File file = Paths.get(COORDINATOR_FILES_DIR, department + ".txt").toFile();
            if (!file.exists()) {
                System.out.println("No employee file found for department: " + department);
                continue;
            }

            try (BufferedReader reader = new BufferedReader(new FileReader(file))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    String[] parts = line.split(";", 9);
                    if (parts.length == 9) {
                        String username = parts[0];
                        String password = parts[1];
                        String token = parts[2];
                        String deptFromFile = parts[3];
                        String role = parts[4];
                        boolean canAdd = Boolean.parseBoolean(parts[5]);
                        boolean canDelete = Boolean.parseBoolean(parts[6]);
                        boolean canModify = Boolean.parseBoolean(parts[7]);
                        boolean canRetrieve = Boolean.parseBoolean(parts[8]);

                        if (deptFromFile.equals(department)) {
                            list.add(new EmployeeRecord(username, password, token, department, role,
                                                        canAdd, canDelete, canModify, canRetrieve));
                        }
                    } else {
                        System.err.println("Skipping malformed line in " + department + ".txt: " + line);
                    }
                }
                System.out.println("Loaded " + list.size() + " employees for department: " + department);
            } catch (IOException e) {
                System.err.println("Error loading employees from file for department " + department + ": " + e.getMessage());
                e.printStackTrace();
            }
        }
    }

    /**
     * Saves a single employee record to its respective department file.
     * Appends the new record to the file.
     *
     * @param emp The EmployeeRecord to save.
     */
    private void saveEmployeeToFile(EmployeeRecord emp) {
        File file = Paths.get(COORDINATOR_FILES_DIR, emp.department + ".txt").toFile();
        try (BufferedWriter writer = new BufferedWriter(new FileWriter(file, true))) {
            writer.write(emp.username + ";" + emp.password + ";" + emp.token + ";" + emp.department + ";" + emp.role + ";" +
                         emp.canAddFile + ";" + emp.canDeleteFile + ";" + emp.canModifyFile + ";" + emp.canRetrieveFile);
            writer.newLine();
        } catch (IOException e) {
            System.err.println("Error saving employee to file: " + e.getMessage());
            e.printStackTrace();
        }
    }

    @Override
    public synchronized boolean registerEmployee(String username, String password, String department, String role,
                                                boolean canAddFile, boolean canDeleteFile, boolean canModifyFile, boolean canRetrieveFile) throws RemoteException {
        if (!departmentEmployees.containsKey(department)) {
            System.out.println("Registration failed: Invalid department " + department);
            return false;
        }
        List<EmployeeRecord> list = departmentEmployees.get(department);
        if (list.stream().anyMatch(e -> e.username.equalsIgnoreCase(username))) {
            System.out.println("Registration failed: Username " + username + " already exists in " + department);
            return false;
        }
        String token = department + "_" + UUID.randomUUID().toString().substring(0, 8);

        // Apply permissions based on role, with Managers getting all permissions by default
        boolean finalCanAdd = canAddFile;
        boolean finalCanDelete = canDeleteFile;
        boolean finalCanModify = canModifyFile;
        boolean finalCanRetrieve = canRetrieveFile;

        if ("Manager".equalsIgnoreCase(role)) {
            finalCanAdd = true;
            finalCanDelete = true;
            finalCanModify = true;
            finalCanRetrieve = true;
        }

        EmployeeRecord emp = new EmployeeRecord(username, password, token, department, role,
                                                finalCanAdd, finalCanDelete, finalCanModify, finalCanRetrieve);
        list.add(emp);
        saveEmployeeToFile(emp);
        System.out.println("Registered employee: " + emp.username + " in " + emp.department + " with role " + emp.role +
                           " (Add: " + emp.canAddFile + ", Del: " + emp.canDeleteFile + ", Mod: " + emp.canModifyFile + ", Ret: " + emp.canRetrieveFile + ")");

        createDepartmentOnAllNodes(department);
        return true;
    }

    /**
     * Ensures that a given department directory exists on all currently registered nodes.
     * This is called when a new employee is registered for a department.
     *
     * @param department The name of the department to create on nodes.
     */
    private void createDepartmentOnAllNodes(String department) {
        System.out.println("Attempting to ensure department '" + department + "' exists on all registered nodes...");
        if (nodes.isEmpty()) {
            System.out.println("No nodes registered. Cannot create department directories on nodes.");
            return;
        }
        for (Map.Entry<String, NodeInterface> entry : nodes.entrySet()) {
            String nodeName = entry.getKey();
            NodeInterface node = entry.getValue();
            try {
                boolean success = node.createDepartment(department);
                if (success) {
                    System.out.println("Successfully ensured department '" + department + "' exists on node " + nodeName);
                } else {
                    System.out.println("Failed to ensure department '" + department + "' exists on node " + nodeName);
                }
            } catch (RemoteException e) {
                System.err.println("RemoteException while creating department on node " + nodeName + ": " + e.getMessage());
            }
        }
    }

    @Override
    public synchronized String login(String username, String password, String department) throws RemoteException {
        List<EmployeeRecord> list = departmentEmployees.get(department);
        if (list == null) {
            System.out.println("Login failed: Invalid department " + department);
            return null;
        }
        for (EmployeeRecord e : list) {
            if (e.username.equalsIgnoreCase(username) && e.password.equals(password)) {
                System.out.println("Login successful for user: " + username);
                return e.token;
            }
        }
        System.out.println("Login failed for user: " + username + " in department " + department + ": Invalid credentials.");
        return null;
    }

    /**
     * Finds an EmployeeRecord by its authentication token.
     *
     * @param token The authentication token to search for.
     * @return The EmployeeRecord if found, null otherwise.
     */
    private EmployeeRecord findByToken(String token) {
        if (token == null) return null;
        for (List<EmployeeRecord> list : departmentEmployees.values()) {
            for (EmployeeRecord e : list) {
                if (e.token.equals(token)) return e;
            }
        }
        return null;
    }

    @Override
    public synchronized boolean performFileOperation(String token, String departmentFromToken, String operation, String filename, String content) throws RemoteException {
        EmployeeRecord emp = findByToken(token);
        if (emp == null) {
            System.out.println("Invalid token. Operation denied.");
            return false;
        }
        if (!emp.department.equals(departmentFromToken)) {
            System.out.println("Token department mismatch. Operation denied for user " + emp.username + ".");
            return false;
        }

        // Check permissions based on the requested operation
        switch (operation.toLowerCase()) {
            case "add":
                if (!emp.canAddFile) {
                    System.out.println("User " + emp.username + " does not have permission to add files.");
                    return false;
                }
                break;
            case "delete":
                if (!emp.canDeleteFile) {
                    System.out.println("User " + emp.username + " does not have permission to delete files.");
                    return false;
                }
                break;
            case "modify":
                if (!emp.canModifyFile) {
                    System.out.println("User " + emp.username + " does not have permission to modify files.");
                    return false;
                }
                break;
            default:
                System.out.println("Invalid operation: " + operation);
                return false;
        }

        System.out.println("Performing operation '" + operation + "' on file '" + filename + "' in department '" + departmentFromToken + "' for user " + emp.username);

        if (nodeNamesList.isEmpty()) {
            System.out.println("No active nodes registered. Cannot perform file operation.");
            return false;
        }

        // Retry logic for file operations across nodes
        for (int retryCount = 0; retryCount < MAX_OPERATION_RETRIES; retryCount++) {
            String targetNodeName = null;
            NodeInterface targetNode = null;
            boolean nodeFoundInAttempt = false;

            List<String> currentNodesCopy;
            synchronized (nodeNamesList) {
                currentNodesCopy = new ArrayList<>(nodeNamesList);
            }

            if (currentNodesCopy.isEmpty()) {
                System.out.println("No available nodes to try in this retry attempt. Exiting.");
                return false;
            }

            // Find an active node for this attempt
            for (int i = 0; i < currentNodesCopy.size(); i++) {
                String currentNodeId = currentNodesCopy.get((nextNodeIndex + i) % currentNodesCopy.size());
                NodeInterface currentNode = nodes.get(currentNodeId);

                if (currentNode != null) {
                    try {
                        // Simple connectivity test
                        currentNode.createDepartment("temp");
                        targetNodeName = currentNodeId;
                        targetNode = currentNode;
                        nodeFoundInAttempt = true;
                        // Advance Round Robin index only if this node is chosen
                        nextNodeIndex = (nextNodeIndex + i + 1) % currentNodesCopy.size();
                        break;
                    } catch (RemoteException ex) {
                        System.err.println("Node " + currentNodeId + " is unresponsive. Removing it from active list. Error: " + ex.getMessage());
                        synchronized (nodeNamesList) {
                            nodes.remove(currentNodeId);
                            nodeNamesList.remove(currentNodeId);
                            nodeSyncPorts.remove(currentNodeId);
                        }
                        // Continue to find another node in the current iteration if this one failed
                    }
                }
            }

            if (!nodeFoundInAttempt) {
                System.out.println("No available nodes for operation in retry attempt " + (retryCount + 1) + ". Retrying after delay...");
                try {
                    Thread.sleep(RETRY_DELAY_MS * (retryCount + 1));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    System.err.println("Operation retry sleep interrupted.");
                }
                continue; // Move to the next retry attempt
            }

            boolean successOnNode = false;
            try {
                System.out.println("Attempting operation on node: " + targetNodeName + " (Retry " + (retryCount + 1) + "/" + MAX_OPERATION_RETRIES + ")");
                switch (operation.toLowerCase()) {
                    case "add":
                        successOnNode = targetNode.addFile(departmentFromToken, filename, content);
                        break;
                    case "delete":
                        successOnNode = targetNode.deleteFile(departmentFromToken, filename);
                        break;
                    case "modify":
                        successOnNode = targetNode.modifyFile(departmentFromToken, filename, content);
                        break;
                }
                if (successOnNode) {
                    System.out.println("File operation '" + operation + "' on '" + filename + "' successful on node " + targetNodeName);
                    return true; // Operation succeeded, return true
                } else {
                    System.out.println("File operation '" + operation + "' on '" + filename + "' failed on node " + targetNodeName + ". Attempting next retry...");
                }
            } catch (RemoteException e) {
                System.err.println("RemoteException during file operation on node " + targetNodeName + ": " + e.getMessage() + ". Attempting next retry...");
                // Node failed during operation, remove it and try another in the next retry
                synchronized (nodeNamesList) {
                    nodes.remove(targetNodeName);
                    nodeNamesList.remove(targetNodeName);
                    nodeSyncPorts.remove(targetNodeName);
                    if (!nodeNamesList.isEmpty()) {
                        nextNodeIndex %= nodeNamesList.size();
                    } else {
                        nextNodeIndex = 0;
                    }
                }
            }
            // If operation failed on the selected node, loop to next retry attempt
        }
        System.out.println("File operation '" + operation + "' on file '" + filename + "' failed after " + MAX_OPERATION_RETRIES + " retries.");
        return false;
    }

    @Override
    public void registerNode(String nodeName) throws RemoteException {
        try {
            int nodeRmiPort = 1100 + Integer.parseInt(nodeName);
            int nodeSyncPort = 12000 + Integer.parseInt(nodeName);

            Registry reg = LocateRegistry.getRegistry("localhost", nodeRmiPort);
            NodeInterface node = (NodeInterface) reg.lookup("Node" + nodeName);
            nodes.put(nodeName, node);

            synchronized (nodeNamesList) {
                if (!nodeNamesList.contains(nodeName)) {
                    nodeNamesList.add(nodeName);
                }
            }
            nodeSyncPorts.put(nodeName, nodeSyncPort);

            System.out.println("Node " + nodeName + " (RMI port " + nodeRmiPort + ", Sync port " + nodeSyncPort + ") registered successfully with Coordinator.");

            // Ensure existing departments exist on the newly registered node
            for (String existingDepartment : departmentEmployees.keySet()) {
                System.out.println("Ensuring department '" + existingDepartment + "' exists on newly registered node " + nodeName);
                node.createDepartment(existingDepartment);
            }

        } catch (Exception e) {
            System.err.println("Failed to register node " + nodeName + ". Ensure the node server is running and RMI registry is accessible.");
            e.printStackTrace();
        }
    }

    /**
     * Schedules a daily file synchronization process between all registered nodes.
     *
     * @param hour The hour of the day (0-23) to start the synchronization.
     * @param minute The minute of the hour (0-59) to start the synchronization.
     */
    public void scheduleDailySync(int hour, int minute) {
        Calendar calendar = Calendar.getInstance();
        calendar.set(Calendar.HOUR_OF_DAY, hour);
        calendar.set(Calendar.MINUTE, minute);
        calendar.set(Calendar.SECOND, 0);

        Date initialTime = calendar.getTime();
        if (initialTime.before(new Date())) {
            calendar.add(Calendar.DAY_OF_MONTH, 1); // Schedule for next day if time has passed today
            initialTime = calendar.getTime();
        }

        long initialDelay = initialTime.getTime() - System.currentTimeMillis();
        long dailyInterval = TimeUnit.DAYS.toMillis(1);

        System.out.println("Scheduling daily synchronization at " + hour + ":" + minute + " (initial delay: " + initialDelay / 1000 + " seconds)");

        scheduler.scheduleAtFixedRate(this::startSynchronization, initialDelay, dailyInterval, TimeUnit.MILLISECONDS);
    }

    /**
     * Initiates the file synchronization process between all pairs of active nodes.
     */
    private void startSynchronization() {
        System.out.println("\n--- Starting daily file synchronization ---");
        List<String> currentNodes;
        synchronized (nodeNamesList) {
            currentNodes = new ArrayList<>(nodeNamesList);
        }

        if (currentNodes.size() < 2) {
            System.out.println("Not enough nodes to synchronize. Need at least 2 nodes.");
            return;
        }

        for (int i = 0; i < currentNodes.size(); i++) {
            for (int j = i + 1; j < currentNodes.size(); j++) {
                String node1Name = currentNodes.get(i);
                String node2Name = currentNodes.get(j);
                System.out.println("Synchronizing between Node " + node1Name + " and Node " + node2Name);
                try {
                    synchronizeTwoNodes(node1Name, node2Name);
                } catch (RemoteException e) {
                    System.err.println("Error during synchronization between " + node1Name + " and " + node2Name + ": " + e.getMessage());
                    e.printStackTrace();
                }
            }
        }
        System.out.println("--- Daily file synchronization complete ---");
    }

    /**
     * Synchronizes files between two specified nodes using Socket communication.
     * It compares file metadata (last modified time) and transfers newer or missing files.
     *
     * @param nodeA_name The name of the first node.
     * @param nodeB_name The name of the second node.
     * @throws RemoteException If an error occurs during socket communication or file transfer.
     */
    private void synchronizeTwoNodes(String nodeA_name, String nodeB_name) throws RemoteException {
        System.out.println("Fetching file metadata from nodes via Sockets...");

        List<FileMeta> filesMetaA = new ArrayList<>();
        List<FileMeta> filesMetaB = new ArrayList<>();

        Integer nodeA_syncPort = nodeSyncPorts.get(nodeA_name);
        Integer nodeB_syncPort = nodeSyncPorts.get(nodeB_name);

        if (nodeA_syncPort == null || nodeB_syncPort == null) {
            System.err.println("Synchronization failed: Missing sync port for one or both nodes (" + nodeA_name + ", " + nodeB_name + ")");
            return;
        }

        try {
            filesMetaA = getFilesMetaFromNodeViaSocket(nodeA_syncPort);
            filesMetaB = getFilesMetaFromNodeViaSocket(nodeB_syncPort);

        } catch (IOException | ClassNotFoundException e) { // Catch ClassNotFoundException here
            System.err.println("Error fetching metadata via Socket for sync: " + e.getMessage());
            throw new RemoteException("Socket sync error during metadata fetch: " + e.getMessage(), e);
        }

        Map<String, Long> mapA = filesMetaA.stream()
            .collect(Collectors.toMap(fm -> fm.relativePath, fm -> fm.lastModified));
        Map<String, Long> mapB = filesMetaB.stream()
            .collect(Collectors.toMap(fm -> fm.relativePath, fm -> fm.lastModified));

        List<FileMeta> filesToSyncAtoB = new ArrayList<>();
        for (FileMeta fmA : filesMetaA) {
            // File A is newer or doesn't exist on B
            if (!mapB.containsKey(fmA.relativePath) || mapB.get(fmA.relativePath) < fmA.lastModified) {
                filesToSyncAtoB.add(fmA);
            }
        }

        List<FileMeta> filesToSyncBtoA = new ArrayList<>();
        for (FileMeta fmB : filesMetaB) {
            // File B is newer or doesn't exist on A
            if (!mapA.containsKey(fmB.relativePath) || mapA.get(fmB.relativePath) < fmB.lastModified) {
                filesToSyncBtoA.add(fmB);
            }
        }

        System.out.println("Files to sync from " + nodeA_name + " to " + nodeB_name + ": " + filesToSyncAtoB.size());
        System.out.println("Files to sync from " + nodeB_name + " to " + nodeA_name + ": " + filesToSyncBtoA.size());

        // Perform actual file transfers
        for (FileMeta fm : filesToSyncAtoB) {
            try {
                byte[] content = requestFileFromNodeViaSocket(nodeA_syncPort, fm.relativePath);
                if (content != null) {
                    receiveFileOnNodeViaSocket(nodeB_syncPort, fm.relativePath, content);
                } else {
                    System.err.println("Failed to get content for " + fm.relativePath + " from " + nodeA_name);
                }
            } catch (IOException | ClassNotFoundException e) { // Catch ClassNotFoundException here
                System.err.println("Error syncing file " + fm.relativePath + " from " + nodeA_name + " to " + nodeB_name + " via Socket: " + e.getMessage());
            }
        }

        for (FileMeta fm : filesToSyncBtoA) {
            try {
                byte[] content = requestFileFromNodeViaSocket(nodeB_syncPort, fm.relativePath);
                if (content != null) {
                    receiveFileOnNodeViaSocket(nodeA_syncPort, fm.relativePath, content);
                } else {
                    System.err.println("Failed to get content for " + fm.relativePath + " from " + nodeB_name);
                }
            } catch (IOException | ClassNotFoundException e) { // Catch ClassNotFoundException here
                System.err.println("Error syncing file " + fm.relativePath + " from " + nodeB_name + " to " + nodeA_name + " via Socket: " + e.getMessage());
            }
        }
        System.out.println("Synchronization between nodes complete via Sockets.");
    }

    /**
     * Requests file metadata from a remote node via Socket.
     *
     * @param nodeSyncPort The sync port of the target node.
     * @return A list of FileMeta objects from the node.
     * @throws IOException If a network or I/O error occurs.
     * @throws ClassNotFoundException If a class is not found during deserialization.
     */
    private List<FileMeta> getFilesMetaFromNodeViaSocket(int nodeSyncPort) throws IOException, ClassNotFoundException {
        try (Socket socket = new Socket("localhost", nodeSyncPort);
             ObjectOutputStream out = new ObjectOutputStream(socket.getOutputStream());
             ObjectInputStream in = new ObjectInputStream(socket.getInputStream())) {

            out.writeObject("GET_FILES_META");
            out.flush();
            return (List<FileMeta>) in.readObject();

        }
    }

    /**
     * Requests the content of a specific file from a remote node via Socket.
     *
     * @param nodeSyncPort The sync port of the target node.
     * @param relativePath The relative path of the file to request.
     * @return The file content as a byte array, or null if not found.
     * @throws IOException If a network or I/O error occurs.
     * @throws ClassNotFoundException If a class is not found during deserialization.
     */
    private byte[] requestFileFromNodeViaSocket(int nodeSyncPort, String relativePath) throws IOException, ClassNotFoundException {
        try (Socket socket = new Socket("localhost", nodeSyncPort);
             ObjectOutputStream out = new ObjectOutputStream(socket.getOutputStream());
             ObjectInputStream in = new ObjectInputStream(socket.getInputStream())) {

            out.writeObject("REQUEST_FILE:" + relativePath);
            out.flush();
            return (byte[]) in.readObject();

        }
    }

    /**
     * Sends file content to a remote node for reception via Socket.
     *
     * @param nodeSyncPort The sync port of the target node.
     * @param relativePath The relative path where the file should be saved on the node.
     * @param content The content of the file as a byte array.
     * @return true if the file was received and saved successfully on the node.
     * @throws IOException If a network or I/O error occurs.
     * @throws ClassNotFoundException If a class is not found during deserialization.
     */
    private boolean receiveFileOnNodeViaSocket(int nodeSyncPort, String relativePath, byte[] content) throws IOException, ClassNotFoundException {
        try (Socket socket = new Socket("localhost", nodeSyncPort);
             ObjectOutputStream out = new ObjectOutputStream(socket.getOutputStream());
             ObjectInputStream in = new ObjectInputStream(socket.getInputStream())) {

            out.writeObject("RECEIVE_FILE:" + relativePath);
            out.writeObject(content);
            out.flush();
            return (boolean) in.readObject();

        }
    }

    @Override
    public byte[] retrieveFile(String token, String relativePath) throws RemoteException {
        EmployeeRecord emp = findByToken(token);
        if (emp == null) {
            System.out.println("Invalid token. File retrieval denied.");
            return null;
        }

        // Check retrieve permission
        if (!emp.canRetrieveFile) {
            System.out.println("User " + emp.username + " does not have permission to retrieve files.");
            return null;
        }

        System.out.println("User " + emp.username + " (Department: " + emp.department + ") requesting file: " + relativePath);

        List<String> currentNodes;
        synchronized (nodeNamesList) {
            currentNodes = new ArrayList<>(nodeNamesList);
        }

        if (currentNodes.isEmpty()) {
            System.out.println("No nodes registered. Cannot retrieve file.");
            return null;
        }

        byte[] fileContent = null;
        // Retry logic for file retrieval
        for (int retryCount = 0; retryCount < MAX_OPERATION_RETRIES; retryCount++) {
            String targetNodeName = null;
            Integer targetNodeSyncPort = null;
            boolean nodeFoundInAttempt = false;

            List<String> currentNodesCopy;
            synchronized (nodeNamesList) {
                currentNodesCopy = new ArrayList<>(nodeNamesList);
            }

            if (currentNodesCopy.isEmpty()) {
                System.out.println("No available nodes to try in this retry attempt. Exiting.");
                return null;
            }

            // Find an active node for this attempt
            for (int i = 0; i < currentNodesCopy.size(); i++) {
                String currentNodeId = currentNodesCopy.get((nextNodeIndex + i) % currentNodesCopy.size());
                NodeInterface currentNode = nodes.get(currentNodeId); // RMI object to check liveness
                Integer currentNodeSyncPort = nodeSyncPorts.get(currentNodeId); // Socket port for actual retrieval

                if (currentNode != null && currentNodeSyncPort != null) {
                    try {
                        currentNode.createDepartment("temp"); // Liveness check via RMI
                        targetNodeName = currentNodeId;
                        targetNodeSyncPort = currentNodeSyncPort;
                        nodeFoundInAttempt = true;
                        nextNodeIndex = (nextNodeIndex + i + 1) % currentNodesCopy.size();
                        break;
                    } catch (RemoteException ex) {
                        System.err.println("Node " + currentNodeId + " is unresponsive. Removing it from active list. Error: " + ex.getMessage());
                        synchronized (nodeNamesList) {
                            nodes.remove(currentNodeId);
                            nodeNamesList.remove(currentNodeId);
                            nodeSyncPorts.remove(currentNodeId);
                        }
                    }
                }
            }

            if (!nodeFoundInAttempt) {
                System.out.println("No available nodes for retrieval in retry attempt " + (retryCount + 1) + ". Retrying after delay...");
                try {
                    Thread.sleep(RETRY_DELAY_MS * (retryCount + 1));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    System.err.println("Retrieval retry sleep interrupted.");
                }
                continue; // Move to the next retry attempt
            }

            try {
                System.out.println("Attempting to retrieve file from node " + targetNodeName + " (via Socket) (Retry " + (retryCount + 1) + "/" + MAX_OPERATION_RETRIES + ")");
                fileContent = requestFileFromNodeViaSocket(targetNodeSyncPort, relativePath);
                if (fileContent != null) {
                    System.out.println("File '" + relativePath + "' retrieved successfully from node " + targetNodeName);
                    return fileContent; // File found and retrieved, return content
                } else {
                    System.out.println("File '" + relativePath + "' not found on node " + targetNodeName + ". Attempting next retry...");
                }
            } catch (IOException | ClassNotFoundException e) { // Catch ClassNotFoundException here
                System.err.println("Error retrieving file from node " + targetNodeName + " (via Socket): " + e.getMessage() + ". Attempting next retry...");
                // Socket communication failed, remove node and try another
                synchronized (nodeNamesList) {
                    nodes.remove(targetNodeName);
                    nodeNamesList.remove(targetNodeName);
                    nodeSyncPorts.remove(targetNodeName);
                    if (!nodeNamesList.isEmpty()) {
                        nextNodeIndex %= nodeNamesList.size();
                    } else {
                        nextNodeIndex = 0;
                    }
                }
            }
        }

        System.out.println("File '" + relativePath + "' not found on any available node or all nodes failed after " + MAX_OPERATION_RETRIES + " retries.");
        return null;
    }
}