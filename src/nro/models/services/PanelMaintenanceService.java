package nro.models.services;

import nro.models.data.LocalManager;
import nro.models.data.LocalResultSet;
import nro.models.server.Client;
import nro.models.utils.Logger;

/** Reversible login maintenance controlled by the web panel. */
public final class PanelMaintenanceService {
    private static final long REFRESH_MS = 3_000L;
    private static PanelMaintenanceService instance;
    private volatile boolean enabled;
    private volatile String notice = "Máy chủ đang bảo trì, vui lòng quay lại sau.";
    private long lastRefresh;
    private boolean reportedError;

    private PanelMaintenanceService() {}

    public static synchronized PanelMaintenanceService gI() {
        if (instance == null) {
            instance = new PanelMaintenanceService();
        }
        return instance;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public String getNotice() {
        return notice;
    }

    public void refreshIfDue() {
        long now = System.currentTimeMillis();
        if (now - lastRefresh < REFRESH_MS) {
            return;
        }
        lastRefresh = now;
        LocalResultSet rs = null;
        try {
            rs = LocalManager.executeQuery("SELECT enabled, notice FROM server_maintenance WHERE id = 1");
            if (rs.next()) {
                boolean nextEnabled = rs.getBoolean("enabled");
                String nextNotice = rs.getString("notice");
                if (nextNotice != null && !nextNotice.isBlank()) {
                    notice = nextNotice;
                }
                boolean justEnabled = nextEnabled && !enabled;
                enabled = nextEnabled;
                LocalManager.executeUpdate(
                        "UPDATE server_maintenance SET heartbeat_at = NOW(), online_count = ? WHERE id = 1",
                        Client.gI().getPlayers().size());
                if (justEnabled) {
                    Service.gI().sendThongBaoAllPlayer(notice);
                    new Thread(() -> Client.gI().close(), "Panel maintenance disconnect").start();
                }
            }
            reportedError = false;
        } catch (Exception e) {
            if (!reportedError) {
                Logger.logException(PanelMaintenanceService.class, e);
                reportedError = true;
            }
        } finally {
            if (rs != null) {
                rs.dispose();
            }
        }
    }
}
