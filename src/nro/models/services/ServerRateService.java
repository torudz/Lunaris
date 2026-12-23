package nro.models.services;

import nro.models.data.LocalManager;
import nro.models.data.LocalResultSet;
import nro.models.server.Manager;
import nro.models.utils.Logger;

/** Reads panel rate settings without restarting the game server. */
public final class ServerRateService {
    private static final long REFRESH_MS = 10_000L;
    private static ServerRateService instance;
    private long lastRefresh;
    private boolean reportedError;

    private ServerRateService() {}

    public static synchronized ServerRateService gI() {
        if (instance == null) {
            instance = new ServerRateService();
        }
        return instance;
    }

    public void refreshIfDue() {
        long now = System.currentTimeMillis();
        if (now - lastRefresh < REFRESH_MS) {
            return;
        }
        lastRefresh = now;
        LocalResultSet rs = null;
        try {
            rs = LocalManager.executeQuery("SELECT exp_fixed, exp_bonus, all_rate, drop_rate, gold_rate "
                    + "FROM server_rate_config WHERE id = 1");
            if (rs.next()) {
                int expFixed = rs.getInt("exp_fixed");
                int expBonus = rs.getInt("exp_bonus");
                int allRate = rs.getInt("all_rate");
                int dropRate = rs.getInt("drop_rate");
                int goldRate = rs.getInt("gold_rate");
                if (expFixed >= 1 && expBonus >= 1 && expBonus <= Byte.MAX_VALUE
                        && allRate >= 1 && dropRate >= 1 && goldRate >= 1) {
                    Manager.RATE_EXP_FIXED_SERVER = expFixed;
                    Manager.RATE_EXP_SERVER = (byte) expBonus;
                    Manager.RATE_ALL_SERVER = allRate;
                    Manager.RATE_DROP_SERVER = dropRate;
                    Manager.RATE_GOLD_SERVER = goldRate;
                }
            }
            reportedError = false;
        } catch (Exception e) {
            if (!reportedError) {
                Logger.logException(ServerRateService.class, e);
                reportedError = true;
            }
        } finally {
            if (rs != null) {
                rs.dispose();
            }
        }
    }
}
