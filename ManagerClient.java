import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.util.Scanner;

/**
 * Client application for a Manager to register new employees.
 * This client provides the ability to define specific file permissions for 'Employee' roles.
 */
public class ManagerClient {
    public static void main(String[] args) {
        try (Scanner scanner = new Scanner(System.in)) { // Use try-with-resources to ensure scanner is closed
            Registry registry = LocateRegistry.getRegistry("localhost", 5000);
            Coordinator coordinator = (Coordinator) registry.lookup("CoordinatorService");

            System.out.println("--- Manager Client for Employee Registration ---");
            System.out.print("Enter username for new employee: ");
            String username = scanner.nextLine();
            System.out.print("Enter password for new employee: ");
            String password = scanner.nextLine();
            System.out.print("Enter department (QA / Development / Design): ");
            String department = scanner.nextLine();
            System.out.print("Enter role (Manager / Employee): ");
            String role = scanner.nextLine();

            // Initialize permissions. Coordinator will set these to true for "Manager" role anyway.
            boolean canAdd = false;
            boolean canDelete = false;
            boolean canModify = false;
            boolean canRetrieve = false;

            // If the role is "Employee", explicitly ask for permissions
            if ("Employee".equalsIgnoreCase(role)) {
                System.out.println("\n--- Set Permissions for Employee ---");
                System.out.print("Grant permission to add files? (yes/no): ");
                canAdd = scanner.nextLine().equalsIgnoreCase("yes");
                System.out.print("Grant permission to delete files? (yes/no): ");
                canDelete = scanner.nextLine().equalsIgnoreCase("yes");
                System.out.print("Grant permission to modify files? (yes/no): ");
                canModify = scanner.nextLine().equalsIgnoreCase("yes");
                System.out.print("Grant permission to retrieve files? (yes/no): ");
                canRetrieve = scanner.nextLine().equalsIgnoreCase("yes");
            } else if ("Manager".equalsIgnoreCase(role)) {
                // If it's a Manager, CoordinatorImpl will grant all permissions,
                // but we can set them here for clarity if desired.
                canAdd = true;
                canDelete = true;
                canModify = true;
                canRetrieve = true;
                System.out.println("Registering a Manager. All file permissions granted by default.");
            } else {
                System.out.println("Invalid role entered. Employee will be registered with no file permissions.");
            }

            // Call the registerEmployee method with all permission flags
            boolean success = coordinator.registerEmployee(username, password, department, role,
                                                            canAdd, canDelete, canModify, canRetrieve);
            if (success) {
                System.out.println("✔️ Employee registration successful for user: " + username);
                System.out.println("Permissions: Add=" + canAdd + ", Delete=" + canDelete +
                                   ", Modify=" + canModify + ", Retrieve=" + canRetrieve);
            } else {
                System.out.println("❌ Employee registration failed. Possible reasons: username already exists or invalid department.");
            }
        } catch (Exception e) {
            System.err.println("Manager Client encountered an error:");
            e.printStackTrace();
        }
    }
}