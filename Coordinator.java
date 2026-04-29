import java.rmi.Remote;
import java.rmi.RemoteException;
import java.util.List;
import java.util.Map;

/**
 * Remote interface for the Coordinator service.
 * Defines the RMI methods available to clients (EmployeeClient, ManagerClient).
 */
public interface Coordinator extends Remote {

    /**
     * Registers a new employee with the system.
     * Permissions for file operations can be specified during registration.
     * Managers typically get all permissions by default.
     *
     * @param username The new employee's username.
     * @param password The new employee's password.
     * @param department The department the employee will belong to.
     * @param role The role of the employee (e.g., "Manager", "Employee").
     * @param canAddFile Permission to add files.
     * @param canDeleteFile Permission to delete files.
     * @param canModifyFile Permission to modify files.
     * @param canRetrieveFile Permission to retrieve files.
     * @return true if registration was successful, false otherwise (e.g., username already exists).
     * @throws RemoteException If an RMI-related error occurs.
     */
    boolean registerEmployee(String username, String password, String department, String role,
                             boolean canAddFile, boolean canDeleteFile, boolean canModifyFile, boolean canRetrieveFile) throws RemoteException;

    /**
     * Authenticates an employee and returns an authentication token if successful.
     *
     * @param username The employee's username.
     * @param password The employee's password.
     * @param department The employee's department.
     * @return A unique token if login is successful, null otherwise.
     * @throws RemoteException If an RMI-related error occurs.
     */
    String login(String username, String password, String department) throws RemoteException;

    /**
     * Performs a file operation (add, delete, or modify) on behalf of an authenticated user.
     * Permissions are checked by the Coordinator based on the user's role.
     *
     * @param token The authentication token of the logged-in user.
     * @param departmentFromToken The department associated with the token (for validation).
     * @param operation The type of file operation ("add", "delete", "modify").
     * @param filename The name of the file to operate on.
     * @param content The content for "add" or "modify" operations (can be null for "delete").
     * @return true if the file operation was successful, false otherwise (e.g., permission denied, file not found).
     * @throws RemoteException If an RMI-related error occurs.
     */
    boolean performFileOperation(String token, String departmentFromToken, String operation, String filename, String content) throws RemoteException;

    /**
     * Registers a storage node with the Coordinator.
     * This method is typically called by a NodeServer when it starts up.
     *
     * @param nodeName The unique name/ID of the node.
     * @throws RemoteException If an RMI-related error occurs.
     */
    void registerNode(String nodeName) throws RemoteException;

    /**
     * Retrieves the content of a file on behalf of an authenticated user.
     * Permissions are checked by the Coordinator based on the user's role.
     *
     * @param token The authentication token of the logged-in user.
     * @param relativePath The relative path of the file to retrieve (e.g., "Development/my_file.txt").
     * @return The file content as a byte array, or null if retrieval fails (e.g., permission denied, file not found).
     * @throws RemoteException If an RMI-related error occurs.
     */
    byte[] retrieveFile(String token, String relativePath) throws RemoteException;
}