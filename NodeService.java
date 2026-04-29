import java.rmi.Remote;
import java.rmi.RemoteException;

public interface NodeService extends Remote {
    boolean performOperation(String department, String operation, String filename, String content, String username, String role) throws RemoteException;
}
