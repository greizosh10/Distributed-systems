public class SyncMain {
    public static void main(String[] args) throws Exception {
        int nodeNumber = Integer.parseInt(args[0]);
        int port = 5000 + nodeNumber;
        String storagePath = "storage_node_1" + nodeNumber;

        // تشغيل سيرفر المزامنة
        new Thread(new SyncServer(port, storagePath)).start();

        // انتظر ليبدأ السيرفر
        Thread.sleep(2000);

        // من العقدة 1 فقط، قم بالمزامنة مع العقدتين 2 و 3
        if (nodeNumber == 1) {
            SyncClient.sync("storage_node_1", "localhost", 5002);
            SyncClient.sync("storage_node_1", "localhost", 5003);
        }
    }
}
