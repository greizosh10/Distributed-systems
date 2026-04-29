import java.io.Serializable;

/**
 * Represents an employee record with their credentials, department, role,
 * and file operation permissions.
 */
public class EmployeeRecord implements Serializable {
    public String username;
    public String password;
    public String token;
    public String department;
    public String role;
    public boolean canAddFile;
    public boolean canDeleteFile;
    public boolean canModifyFile;
    public boolean canRetrieveFile;

    /**
     * Constructs a new EmployeeRecord.
     *
     * @param username The employee's username.
     * @param password The employee's password.
     * @param token The unique authentication token for the employee.
     * @param department The department the employee belongs to.
     * @param role The role of the employee (e.g., "Manager", "Employee").
     * @param canAddFile Permission to add new files.
     * @param canDeleteFile Permission to delete files.
     * @param canModifyFile Permission to modify existing files.
     * @param canRetrieveFile Permission to retrieve (read) files.
     */
    public EmployeeRecord(String username, String password, String token, String department, String role,
                          boolean canAddFile, boolean canDeleteFile, boolean canModifyFile, boolean canRetrieveFile) {
        this.username = username;
        this.password = password;
        this.token = token;
        this.department = department;
        this.role = role;
        this.canAddFile = canAddFile;
        this.canDeleteFile = canDeleteFile;
        this.canModifyFile = canModifyFile;
        this.canRetrieveFile = canRetrieveFile;
    }

    @Override
    public String toString() {
        return "EmployeeRecord{" +
               "username='" + username + '\'' +
               ", department='" + department + '\'' +
               ", role='" + role + '\'' +
               ", canAddFile=" + canAddFile +
               ", canDeleteFile=" + canDeleteFile +
               ", canModifyFile=" + canModifyFile +
               ", canRetrieveFile=" + canRetrieveFile +
               '}';
    }
}