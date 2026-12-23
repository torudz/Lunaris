package nro.models.server;

import nro.models.data.LocalManager;
import nro.models.data.LocalResultSet;
import nro.models.player.Player;
import nro.models.network.Message;
import nro.models.services.Service;
import nro.models.utils.Util;
import java.util.ArrayList;
import java.util.List;
import nro.models.utils.Functions;

/**
 *
 * @author By Mr Blue
 * 
 */

public class ServerNotify extends Thread {

    private byte[] gk = new byte[]{67, 104, -61, -96, 111, 32, 109, -31, -69, -85,
        110, 103, 32, 98, -31, -70, -95, 110, 32, -60, -111, -61, -93, 32, 116, -31,
        -69, -101, 105, 32, 118, -31, -69, -101, 105, 32, 109, -61, -95, 121, 32,
        99, 104, -31, -69, -89, 32, 71, 105, 114, 108, 107, 117, 110, 55, 53, 46,
        32, 67, 104, -61, -70, 99, 32, 99, -61, -95, 99, 32, 98, -31, -70, -95,
        110, 32, 99, 104, -58, -95, 105, 32, 103, 97, 109, 101, 32, 118, 117,
        105, 32, 118, -31, -70, -69, 46, 46};
    private long lastTimeGK;

    private final List<String> notifies;

    private static ServerNotify i;

    private ServerNotify() {
        this.notifies = new ArrayList<>();
        this.start();
    }

    public static ServerNotify gI() {
        if (i == null) {
            i = new ServerNotify();
        }
        return i;
    }

    @Override
    public void run() {
        while (!Maintenance.isRunning) {
            try {
                while (!notifies.isEmpty()) {
                    ThongBao(notifies.remove(0));
                }
                if (Util.canDoWithTime(this.lastTimeGK, 500000)) {
                    ThongBao("Chào mừng bạn đã đến server Ngọc Rồng Online");
                    this.lastTimeGK = System.currentTimeMillis();
                }
            } catch (Exception ignored) {

            }
            try {
                Thread.sleep(1000);
            } catch (InterruptedException ignored) {
            }
        }
    }

    private void ThongBao(String text) {
        Message msg;
        try {
            msg = new Message(93);
            msg.writer().writeUTF(text);
            Service.gI().sendMessAllPlayer(msg);
            msg.cleanup();
        } catch (Exception e) {
        }
    }

    public void notify(String text) {
        this.notifies.add(text);
    }

     public void sendNotifyTab(Player player) {
        List<String[]> notices = new ArrayList<>();
        LocalResultSet rows = null;
        try {
            rows = LocalManager.executeQuery("SELECT name, text FROM notify ORDER BY id DESC LIMIT 100");
            while (rows.next()) {
                notices.add(new String[]{rows.getString("name"), rows.getString("text")});
            }
        } catch (Exception ignored) {
            for (String cached : Manager.NOTIFY) {
                String[] parts = cached.split("<>", 2);
                if (parts.length == 2) {
                    notices.add(parts);
                }
            }
        } finally {
            if (rows != null) {
                rows.dispose();
            }
        }
        try {
            Message msg = new Message(50);
            msg.writer().writeByte(10);
            for (short i = 0; i < notices.size(); i++) {
                msg.writer().writeShort(i);
                msg.writer().writeUTF(notices.get(i)[0]);
                msg.writer().writeUTF(notices.get(i)[1]);
            }
            player.sendMessage(msg);
            msg.cleanup();
        } catch (Exception ignored) {
        }
    }
}
