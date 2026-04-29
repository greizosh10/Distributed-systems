import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.util.Calendar;
import java.util.Date;
import java.util.concurrent.TimeUnit;

public class CoordinatorServer {
    public static void main(String[] args) {
        try {
            System.setProperty("java.rmi.server.hostname", "localhost");

            CoordinatorImpl coordinator = new CoordinatorImpl();
            Registry registry = LocateRegistry.createRegistry(5000);
            registry.rebind("CoordinatorService", coordinator);
            System.out.println("Coordinator server started on port 5000");

            coordinator.registerNode("1");
            coordinator.registerNode("2");
            coordinator.registerNode("3");

            // جدولة المزامنة اليومية في وقت معين (مثلاً الساعة 21:25 - 9:25 مساءً)
            coordinator.scheduleDailySync(6, 41); // يمكنك تغيير هذا الوقت حسب الحاجة

        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}