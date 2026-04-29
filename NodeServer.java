import java.rmi.Naming;
import java.rmi.registry.LocateRegistry;

/**
 * Main class to start a Node RMI server.
 * Requires a node ID as a command-line argument.
 */
public class NodeServer {
    public static void main(String[] args) {
        if (args.length == 0) {
            System.err.println("Usage: java NodeServer <nodeId>");
            System.exit(1);
        }
        String nodeName = args[0];
        try {
            int nodePort = 1100 + Integer.parseInt(nodeName); // RMI port for this node

            System.setProperty("java.rmi.server.hostname", "localhost");
            // Create an RMI registry for this node
            LocateRegistry.createRegistry(nodePort);

            NodeImpl node = new NodeImpl(nodeName);
            // Bind the remote object with a unique name in the registry
            Naming.rebind("//localhost:" + nodePort + "/Node" + nodeName, node);

            System.out.println("Node " + nodeName + " is ready at RMI port " + nodePort + " and storing data in storage_node_" + nodeName);
        } catch (Exception e) {
            System.err.println("Node " + nodeName + " exception:");
            e.printStackTrace();
        }
    }
}