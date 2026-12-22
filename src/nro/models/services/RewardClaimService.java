package nro.models.services;

import nro.models.data.LocalManager;
import nro.models.item.Item;
import nro.models.player.Player;

/** Chốt một dòng quà trước khi đưa vật phẩm vào túi, tránh hai yêu cầu nhận cùng dòng. */
public final class RewardClaimService {

    private static final Object[] LOCKS = new Object[256];

    static {
        for (int i = 0; i < LOCKS.length; i++) {
            LOCKS[i] = new Object();
        }
    }

    private RewardClaimService() { }

    public static Object lockFor(long playerId) {
        return LOCKS[(int) (playerId & (LOCKS.length - 1))];
    }

    /** Người gọi phải giữ lockFor(player.id) và đã kiểm tra điều kiện nhận quà. */
    public static boolean claimItem(Player player, int rewardId, Item item) throws Exception {
        if (LocalManager.executeUpdate(
                "UPDATE top_race_rewards SET claimed = 1 "
                + "WHERE id = ? AND player_id = ? AND claimed = 0 "
                + "AND (LEFT(race_type, 4) <> 'CHI_' OR NOT EXISTS "
                + "(SELECT 1 FROM top_race_schedule WHERE id = 1 "
                + "AND start_at <= NOW() AND end_at > NOW()))", rewardId, player.id) != 1) {
            return false;
        }
        boolean added = InventoryService.gI().addItemBag(player, item);
        if (!added) {
            LocalManager.executeUpdate("UPDATE top_race_rewards SET claimed = 0 "
                    + "WHERE id = ? AND player_id = ? AND claimed = 1", rewardId, player.id);
        }
        return added;
    }
}
