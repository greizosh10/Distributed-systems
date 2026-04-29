// EmployeeClient.java
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.util.Scanner;

public class EmployeeClient {
    public static void main(String[] args) {
        try (Scanner scanner = new Scanner(System.in)) {
            Registry registry = LocateRegistry.getRegistry("localhost", 5000);
            Coordinator coordinator = (Coordinator) registry.lookup("CoordinatorService");

            String token = null;
            String currentDepartment = null;

            while (true) {
                System.out.println("\n--- Client Menu ---");
                System.out.println("1. Register Employee");
                System.out.println("2. Login");
                System.out.println("3. Perform File Operation (Add/Delete/Modify)");
                System.out.println("4. Retrieve File (Browse)");
                System.out.println("5. Exit");
                System.out.print("Enter your choice: ");
                int choice = -1;
                try {
                    choice = Integer.parseInt(scanner.nextLine());
                } catch (NumberFormatException e) {
                    System.out.println("Invalid input. Please enter a number.");
                    continue;
                }

                switch (choice) {
                    case 1:
                        System.out.print("Enter username: ");
                        String regUsername = scanner.nextLine();
                        System.out.print("Enter password: ");
                        String regPassword = scanner.nextLine();
                        System.out.print("Enter department (QA, Development, Design): ");
                        String regDepartment = scanner.nextLine();
                        System.out.print("Enter role (Manager/Employee): ");
                        String regRole = scanner.nextLine();

                        boolean canAdd = false; // القيمة الافتراضية للموظف
                        boolean canDelete = false; // القيمة الافتراضية للموظف
                        boolean canModify = false; // القيمة الافتراضية للموظف
                        boolean canRetrieve = false; // القيمة الافتراضية للموظف

                        if ("Employee".equalsIgnoreCase(regRole)) { // إذا كان موظفًا، اطلب الأذونات
                            System.out.print("Grant permission to add files? (yes/no): ");
                            canAdd = scanner.nextLine().equalsIgnoreCase("yes"); //
                            System.out.print("Grant permission to delete files? (yes/no): ");
                            canDelete = scanner.nextLine().equalsIgnoreCase("yes"); //
                            System.out.print("Grant permission to modify files? (yes/no): ");
                            canModify = scanner.nextLine().equalsIgnoreCase("yes"); //
                            System.out.print("Grant permission to retrieve files? (yes/no): ");
                            canRetrieve = scanner.nextLine().equalsIgnoreCase("yes"); //
                        } else if ("Manager".equalsIgnoreCase(regRole)) {
                            // ستقوم CoordinatorImpl تلقائيًا بتعيين هذه إلى true للمدير،
                            // ولكن يمكننا تمريرها هنا للتناسق أو إذا تم استخدام ManagerClient
                            canAdd = true;
                            canDelete = true;
                            canModify = true;
                            canRetrieve = true;
                        }

                        if (coordinator.registerEmployee(regUsername, regPassword, regDepartment, regRole,
                                                        canAdd, canDelete, canModify, canRetrieve)) { // تمرير الأذونات
                            System.out.println("Employee registered successfully.");
                        } else {
                            System.out.println("Employee registration failed.");
                        }
                        break;
                    case 2:
                        System.out.print("Enter username: ");
                        String loginUsername = scanner.nextLine();
                        System.out.print("Enter password: ");
                        String loginPassword = scanner.nextLine();
                        System.out.print("Enter department: ");
                        String loginDepartment = scanner.nextLine();
                        token = coordinator.login(loginUsername, loginPassword, loginDepartment);
                        if (token != null) {
                            System.out.println("Login successful. Your token: " + token);
                            currentDepartment = loginDepartment;
                        } else {
                            System.out.println("Login failed.");
                        }
                        break;
                    case 3:
                        if (token == null) {
                            System.out.println("Please login first.");
                            break;
                        }
                        System.out.print("Enter operation (add, delete, modify): ");
                        String operation = scanner.nextLine();
                        System.out.print("Enter filename: ");
                        String filename = scanner.nextLine();
                        String content = "";
                        if (operation.equalsIgnoreCase("add") || operation.equalsIgnoreCase("modify")) {
                            System.out.print("Enter content: ");
                            content = scanner.nextLine();
                        }
                        // يتم التحقق من الأذونات بواسطة المنسق. نحن فقط نستدعي العملية.
                        if (coordinator.performFileOperation(token, currentDepartment, operation, filename, content)) {
                            System.out.println("File operation successful.");
                        } else {
                            System.out.println("File operation failed.");
                        }
                        break;
                    case 4:
                        if (token == null) {
                            System.out.println("Please login first to browse files.");
                            break;
                        }
                        System.out.print("Enter relative path of the file to retrieve (e.g., Development/my_file.txt): ");
                        String filePath = scanner.nextLine();
                        byte[] fileContent = coordinator.retrieveFile(token, filePath);
                        if (fileContent != null) {
                            System.out.println("File content received:");
                            System.out.println(new String(fileContent));
                        } else {
                            System.out.println("Failed to retrieve file or file not found.");
                        }
                        break;
                    case 5:
                        System.out.println("Exiting client.");
                        return;
                    default:
                        System.out.println("Invalid choice. Please try again.");
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}