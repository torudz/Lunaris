package nro.models.npc_list;

import java.util.List;
import nro.models.consts.ConstNpc;
import nro.models.npc.Npc;
import nro.models.npc.NpcFactory;
import nro.models.map.service.NpcManager;
import nro.models.player.Player;
import nro.models.services.ChiChiTopService;
import nro.models.services.ChiChiTopService.PendingReward;
import nro.models.services.ChiChiTopService.TopDefinition;
import nro.models.services.Service;
import nro.models.shop.ShopService;

public class ChiChi extends Npc {

    private static final int BASE_MENU_WITH_CLAIM = 8_600_000;
    private static final int TOP_MENU_BASE = 8_700_000;
    private static final int BOX_MENU = 8_800_000;
    private static final int PREVIEW_BOX_MENU = 8_800_001;

    private record BaseMenuState(List<Integer> topIds, boolean showClaim) { }

    public ChiChi(int mapId, int status, int cx, int cy, int tempId, int avartar) {
        super(mapId, status, cx, cy, tempId, avartar);
    }

    /** Lệnh admin xem thử box quà, không tạo hoặc nhận vật phẩm. */
    public static void previewRewardBox(Player player) {
        if (!player.isAdmin()) {
            return;
        }
        Npc npc = NpcManager.getByIdAndMap(ConstNpc.CHI_CHI, 5);
        if (!(npc instanceof ChiChi chiChi) || player.zone == null
                || player.zone.map.mapId != 5) {
            Service.gI().sendThongBao(player, "Hãy đến gặp Chi Chi ở map 5 để xem thử box quà top.");
            return;
        }
        if (chiChi.canOpenNpc(player)) {
            chiChi.openRewardBoxPreview(player);
        }
    }

    @Override
    public void openBaseMenu(Player player) {
        if (canOpenNpc(player) && mapId == 5) {
            boolean topRaceActive = nro.models.services.TopRaceService.gI().isRaceActive();
            List<TopDefinition> tops = ChiChiTopService.gI().getVisibleTops();
            boolean showClaim = tops.stream().anyMatch(TopDefinition::canClaim);
            createOtherMenu(player, showClaim ? BASE_MENU_WITH_CLAIM : ConstNpc.BASE_MENU,
                    topRaceActive ? "Đua Top tại Whis đang diễn ra. Các top ở đây sẽ mở sau khi Đua Top kết thúc."
                            : "Bạn muốn hỏi chi?",
                    ChiChiTopService.gI().getBaseMenuLabels(tops, showClaim),
                    new BaseMenuState(tops.stream().map(TopDefinition::id).toList(), showClaim));
        }
    }

    @Override
    public void confirmMenu(Player player, int select) {
        if (!canOpenNpc(player) || mapId != 5) {
            return;
        }
        List<TopDefinition> tops = ChiChiTopService.gI().getVisibleTops();
        boolean showClaim = player.idMark.getIndexMenu() == BASE_MENU_WITH_CLAIM;
        if (player.idMark.isBaseMenu() || showClaim) {
            Object stored = NpcFactory.PLAYERID_OBJECT.get(player.id);
            if (!(stored instanceof BaseMenuState state)) {
                return;
            }
            if (select >= 0 && select < state.topIds().size()) {
                TopDefinition top = tops.stream()
                        .filter(t -> t.id() == state.topIds().get(select)).findFirst().orElse(null);
                if (top == null) {
                    return;
                }
                String message = ChiChiTopService.gI().describeSchedule(top);
                if (!top.started()) {
                    createOtherMenu(player, TOP_MENU_BASE + top.id(), message, "Đóng");
                } else if (top.canClaim()) {
                    createOtherMenu(player, TOP_MENU_BASE + top.id(), message,
                            "Top 100\n" + top.name(), "Xem điểm", "Nhận quà top", "Đóng");
                } else {
                    createOtherMenu(player, TOP_MENU_BASE + top.id(), message,
                            "Top 100\n" + top.name(), "Xem điểm", "Đóng");
                }
            } else if (state.showClaim() && select == state.topIds().size()) {
                openRewardBox(player);
            } else if (select == state.topIds().size() + (state.showClaim() ? 1 : 0)) {
                ShopService.gI().opendShop(player, "SHOP_CHI_CHI", false);
            }
            return;
        }
        if (player.idMark.getIndexMenu() == BOX_MENU) {
            Object stored = NpcFactory.PLAYERID_OBJECT.get(player.id);
            if (stored instanceof List<?> rewards && select >= 0 && select < rewards.size()
                    && rewards.get(select) instanceof PendingReward reward) {
                ChiChiTopService.gI().openRewardChest(player, reward);
            }
            return;
        }
        if (player.idMark.getIndexMenu() == PREVIEW_BOX_MENU) {
            if (!player.isAdmin()) {
                return;
            }
            Object stored = NpcFactory.PLAYERID_OBJECT.get(player.id);
            if (stored instanceof List<?> topIds && select >= 0 && select < topIds.size()
                    && topIds.get(select) instanceof Integer selectedId) {
                ChiChiTopService.gI().getTops().stream()
                        .filter(top -> top.id() == selectedId).findFirst()
                        .ifPresent(top -> ChiChiTopService.gI().openPreviewRewardChest(player, top, 1));
            }
            return;
        }
        int topId = player.idMark.getIndexMenu() - TOP_MENU_BASE;
        for (TopDefinition top : tops) {
            if (top.id() == topId) {
                if (!top.started()) {
                    return;
                }
                if (select == 2 && top.canClaim()) {
                    openRewardBox(player);
                } else {
                    ChiChiTopService.gI().handleTopMenu(player, top, select);
                }
                return;
            }
        }
    }

    private void openRewardBox(Player player) {
        List<PendingReward> rewards = ChiChiTopService.gI().getPendingRewards(player);
        if (rewards.isEmpty()) {
            Service.gI().sendThongBao(player, "Bạn chưa có quà đua top chờ nhận.");
            return;
        }
        String[] labels = new String[rewards.size() + 1];
        for (int i = 0; i < rewards.size(); i++) {
            PendingReward reward = rewards.get(i);
            labels[i] = "EVENT #" + reward.topId() + " TOP " + reward.rank();
        }
        labels[rewards.size()] = "Đóng";
        createOtherMenu(player, BOX_MENU, "Quà đua top chờ nhận", labels, rewards);
    }

    private void openRewardBoxPreview(Player player) {
        List<TopDefinition> tops = ChiChiTopService.gI().getTops();
        if (tops.isEmpty()) {
            Service.gI().sendThongBao(player, "Chưa có top nào để xem thử box quà.");
            return;
        }
        String[] labels = new String[tops.size() + 1];
        for (int i = 0; i < tops.size(); i++) {
            labels[i] = "EVENT #" + tops.get(i).id() + " TOP 1";
        }
        labels[tops.size()] = "Đóng";
        createOtherMenu(player, PREVIEW_BOX_MENU, "Quà đua top chờ nhận [XEM THỬ]", labels,
                tops.stream().map(TopDefinition::id).toList());
    }
}
