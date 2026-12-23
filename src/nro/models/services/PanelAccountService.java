package nro.models.services;

import nro.models.data.LocalManager;
import nro.models.data.LocalResultSet;
import nro.models.player.Player;
import nro.models.server.Client;
import nro.models.utils.Logger;

/** Applies account actions requested by the web panel. */
public final class PanelAccountService {
    private static PanelAccountService instance;
    private boolean reportedError;

    private PanelAccountService() {}

    public static synchronized PanelAccountService gI() {
        if (instance == null) {
            instance = new PanelAccountService();
        }
        return instance;
    }

    public void processPending() {
        LocalResultSet rs = null;
        try {
            rs = LocalManager.executeQuery(
                    "SELECT q.id, q.account_id, a.ban, a.active FROM panel_account_action q "
                    + "JOIN account a ON a.id = q.account_id "
                    + "WHERE q.action = 'KICK' AND q.processed_at IS NULL ORDER BY q.id LIMIT 20");
            while (rs.next()) {
                long actionId = ((Number) rs.getObject("id")).longValue();
                int accountId = rs.getInt("account_id");
                String result = "CANCELLED";
                if (rs.getBoolean("ban") || ((Number) rs.getObject("active")).intValue() == 0) {
                    Player player = Client.gI().getPlayerByUser(accountId);
                    if (player != null && player.getSession() != null) {
                        Client.gI().kickSession(player.getSession());
                        result = "KICKED";
                    } else {
                        result = "OFFLINE";
                    }
                }
                LocalManager.executeUpdate(
                        "UPDATE panel_account_action SET processed_at = NOW(), result = ? "
                        + "WHERE id = ? AND processed_at IS NULL", result, actionId);
            }
            reportedError = false;
        } catch (Exception e) {
            if (!reportedError) {
                Logger.logException(PanelAccountService.class, e);
                reportedError = true;
            }
        } finally {
            if (rs != null) {
                rs.dispose();
            }
        }
    }
}
