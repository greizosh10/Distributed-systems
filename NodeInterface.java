import java.rmi.Remote;
import java.rmi.RemoteException;

/**
 * Remote interface for a storage node.
 * Defines the RMI methods that the Coordinator can invoke on a Node.
 */
public interface NodeInterface extends Remote {
    /**
     * Adds a new file to the specified department on the node.
     *
     * @param department The department directory where the file should be added.
     * @param filename The name of the file to add.
     * @param content The content of the file as a String.
     * @return true if the file was added successfully, false otherwise.
     * @throws RemoteException If an RMI-related error occurs.
     */
    boolean addFile(String department, String filename, String content) throws RemoteException;

    /**
     * Deletes a file from the specified department on the node.
     *
     * @param department The department directory from which the file should be deleted.
     * @param filename The name of the file to delete.
     * @return true if the file was deleted successfully, false if not found or an error occurred.
     * @throws RemoteException If an RMI-related error occurs.
     */
    boolean deleteFile(String department, String filename) throws RemoteException;

    /**
     * Modifies an existing file in the specified department on the node.
     *
     * @param department The department directory where the file to modify is located.
     * @param filename The name of the file to modify.
     * @param content The new content of the file as a String.
     * @return true if the file was modified successfully, false if not found or an error occurred.
     * @throws RemoteException If an RMI-related error occurs.
     */
    boolean modifyFile(String department, String filename, String content) throws RemoteException;

    /**
     * Ensures that a department directory exists on the node.
     * If the directory does not exist, it will be created.
     *
     * @param department The name of the department to create/ensure.
     * @return true if the department directory exists or was created successfully, false otherwise.
     * @throws RemoteException If an RMI-related error occurs.
     */
    boolean createDepartment(String department) throws RemoteException;
}