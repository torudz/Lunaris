package nro.models.event;

import nro.models.consts.ConstFont;
import nro.models.data.LocalManager;
import nro.models.data.LocalResultSet;
import nro.models.item.Item;
import nro.models.npc.Npc;
import nro.models.player.Player;
import nro.models.services.InventoryService;
import nro.models.services.Service;
import nro.models.map.service.ChangeMapService;
import nro.models.utils.Logger;
import org.json.simple.JSONObject;
import org.json.simple.JSONValue;

public class CayThongNoel extends Npc {

    private static final int CHUONG = 1459;
    private static final int QUA_CHAU = 1460;
    private static final int NGOI_SAO = 1461;
    private static final int DAY_KIM_TUYEN = 1462;
    private static final int MOC_TREO_NOEL = 1463;

    private static final int NR_1S = 14;
    private static final int NR_2S = 15;
    private static final int NR_3S = 16;
    private static final int GIA_NGOC = 5;

    private static final int MAP_VUNG_DAT_BANG_GIA = 152;
    private static final String PROGRESS_KEY = "CHRISTMAS_TREE";

    public static int decorateCount = 0;
    private static int expBonusMultiplier = 1;
    private static long expBonusEndTime = 0;
    private static boolean loaded = false;

    public CayThongNoel(int mapId, int status, int cx, int cy, int tempId, int avartar) {
        super(mapId, status, cx, cy, tempId, avartar);
        ensureLoaded();
    }

    private static synchronized void ensureLoaded() {
        if (loaded) {
            return;
        }
        loaded = true;
        LocalResultSet rs = null;
        try {
            rs = LocalManager.executeQuery(
                    "SELECT data_json FROM event_server_progress WHERE event_code = ?", PROGRESS_KEY);
            if (rs.next()) {
                JSONObject obj = (JSONObject) JSONValue.parse(rs.getString("data_json"));
                if (obj != null) {
                    if (obj.get("decorateCount") != null) {
                        decorateCount = Integer.parseInt(obj.get("decorateCount").toString());
                    }
                    if (obj.get("expBonusMultiplier") != null) {
                        expBonusMultiplier = Integer.parseInt(obj.get("expBonusMultiplier").toString());
                    }
                    if (obj.get("expBonusEndTime") != null) {
                        expBonusEndTime = Long.parseLong(obj.get("expBonusEndTime").toString());
                    }
                }
            }
        } catch (Exception e) {
            Logger.logException(CayThongNoel.class, e);
        } finally {
            if (rs != null) {
                rs.dispose();
            }
        }
    }

    private static void saveProgress() {
        try {
            JSONObject obj = new JSONObject();
            obj.put("decorateCount", decorateCount);
            obj.put("expBonusMultiplier", expBonusMultiplier);
            obj.put("expBonusEndTime", expBonusEndTime);
            LocalManager.executeUpdate(
                    "INSERT INTO event_server_progress (event_code, data_json) VALUES (?, ?) "
                    + "ON DUPLICATE KEY UPDATE data_json = VALUES(data_json)",
                    PROGRESS_KEY, obj.toJSONString());
        } catch (Exception e) {
            Logger.logException(CayThongNoel.class, e);
        }
    }

    public static int getExpMultiplier() {
        ensureLoaded();
        if (expBonusMultiplier > 1 && System.currentTimeMillis() < expBonusEndTime) {
            return expBonusMultiplier;
        }
        return 1;
    }

    @Override
    public void openBaseMenu(Player player) {
        if (!canOpenNpc(player)) {
            return;
        }
        String text = "Đang có " + decorateCount + " lượt trang trí\n"
                + ConstFont.BOLD_RED
                + "Trang trí 100 lượt sẽ tặng: x2 exp toàn máy chủ 12 giờ\n"
                + "Trang trí 200 lượt sẽ tặng: x3 exp toàn máy chủ 24 giờ\n"
                + "Trang trí 500 lượt sẽ tặng: x3 exp toàn máy chủ 72 giờ";
        createOtherMenu(player, 0, text,
                "Trang trí\nQuả châu",
                "Trang trí\nNgọc Rồng 1\nsao",
                "Vùng đất\nbăng giá\nSự kiện Noel",
                "Đóng");
    }

    @Override
    public void confirmMenu(Player pl, int select) {
        if (!canOpenNpc(pl)) {
            return;
        }
        switch (pl.idMark.getIndexMenu()) {
            case 0 -> {
                switch (select) {
                    case 0 -> openQuaChauMenu(pl);
                    case 1 -> openNgocRongMenu(pl);
                    case 2 -> ChangeMapService.gI().changeMapBySpaceShip(pl, MAP_VUNG_DAT_BANG_GIA, -1, -1);
                }
            }
            case 1 -> {
                if (select == 0) {
                    decorateQuaChau(pl);
                }
            }
            case 2 -> {
                if (select == 0) {
                    decorateNgocRong(pl);
                }
            }
        }
    }

    private void openQuaChauMenu(Player pl) {
        int c = getItemQuantity(pl, CHUONG);
        int q = getItemQuantity(pl, QUA_CHAU);
        int s = getItemQuantity(pl, NGOI_SAO);
        int d = getItemQuantity(pl, DAY_KIM_TUYEN);
        int m = getItemQuantity(pl, MOC_TREO_NOEL);
        boolean enough = c >= 30 && q >= 30 && s >= 30 && d >= 2 && m >= 1;

        String sb = ConstFont.BOLD_GREEN + "Để trang trí cần\n"
                + formatReq("Chuông", c, 30)
                + formatReq("Quả châu", q, 30)
                + formatReq("Ngôi sao", s, 30)
                + formatReq("Dây kim tuyến", d, 2)
                + formatReq("Móc treo Noel", m, 1);

        if (enough) {
            createOtherMenu(pl, 1, sb, "Đồng ý", "Từ chối");
        } else {
            createOtherMenu(pl, 123, sb, "Từ chối");
        }
    }

    private void openNgocRongMenu(Player pl) {
        int n1 = getItemQuantity(pl, NR_1S);
        int n2 = getItemQuantity(pl, NR_2S);
        int n3 = getItemQuantity(pl, NR_3S);
        boolean enoughItem = n1 >= 1 && n2 >= 1 && n3 >= 1;
        boolean enoughGem = pl.inventory.gem >= GIA_NGOC;

        String sb = ConstFont.BOLD_GREEN + "Để trang trí cần\n"
                + formatReq("Ngọc Rồng 1 sao", n1, 1)
                + formatReq("Ngọc Rồng 2 sao", n2, 1)
                + formatReq("Ngọc Rồng 3 sao", n3, 1)
                + (enoughGem ? ConstFont.BOLD_BLUE : ConstFont.BOLD_RED)
                + "Giá ngọc: " + GIA_NGOC;

        if (enoughItem && enoughGem) {
            createOtherMenu(pl, 2, sb, "Đồng ý", "Từ chối");
        } else {
            createOtherMenu(pl, 123, sb, "Từ chối");
        }
    }

    private void decorateQuaChau(Player pl) {
        Item c = InventoryService.gI().findItemBag(pl, CHUONG);
        Item q = InventoryService.gI().findItemBag(pl, QUA_CHAU);
        Item s = InventoryService.gI().findItemBag(pl, NGOI_SAO);
        Item d = InventoryService.gI().findItemBag(pl, DAY_KIM_TUYEN);
        Item m = InventoryService.gI().findItemBag(pl, MOC_TREO_NOEL);

        if (c == null || c.quantity < 30
                || q == null || q.quantity < 30
                || s == null || s.quantity < 30
                || d == null || d.quantity < 2
                || m == null || m.quantity < 1) {
            Service.gI().sendThongBao(pl, "Bạn không đủ nguyên liệu để trang trí!");
            return;
        }

        InventoryService.gI().subQuantityItemsBag(pl, c, 30);
        InventoryService.gI().subQuantityItemsBag(pl, q, 30);
        InventoryService.gI().subQuantityItemsBag(pl, s, 30);
        InventoryService.gI().subQuantityItemsBag(pl, d, 2);
        InventoryService.gI().subQuantityItemsBag(pl, m, 1);
        InventoryService.gI().sendItemBags(pl);

        onDecorateSuccess(pl);
    }

    private void decorateNgocRong(Player pl) {
        Item n1 = InventoryService.gI().findItemBag(pl, NR_1S);
        Item n2 = InventoryService.gI().findItemBag(pl, NR_2S);
        Item n3 = InventoryService.gI().findItemBag(pl, NR_3S);

        if (n1 == null || n1.quantity < 1
                || n2 == null || n2.quantity < 1
                || n3 == null || n3.quantity < 1
                || pl.inventory.gem < GIA_NGOC) {
            Service.gI().sendThongBao(pl, "Bạn không đủ nguyên liệu hoặc ngọc để trang trí!");
            return;
        }

        InventoryService.gI().subQuantityItemsBag(pl, n1, 1);
        InventoryService.gI().subQuantityItemsBag(pl, n2, 1);
        InventoryService.gI().subQuantityItemsBag(pl, n3, 1);
        pl.inventory.gem -= GIA_NGOC;
        InventoryService.gI().sendItemBags(pl);
        Service.gI().sendMoney(pl);

        onDecorateSuccess(pl);
    }

    private synchronized void onDecorateSuccess(Player pl) {
        ensureLoaded();
        decorateCount++;
        Service.gI().sendThongBao(pl, "Trang trí Cây thông Noel thành công! (Tổng lượt: " + decorateCount + ")");
        if (decorateCount == 100) {
            activateServerExp(2, 12);
        } else if (decorateCount == 200) {
            activateServerExp(3, 24);
        } else if (decorateCount == 500) {
            activateServerExp(3, 72);
        }
        saveProgress();
    }

    private void activateServerExp(int multiplier, int hours) {
        expBonusMultiplier = multiplier;
        expBonusEndTime = System.currentTimeMillis() + hours * 3_600_000L;
        Service.gI().sendThongBaoAllPlayer(
                "Cây thông Noel đã đạt " + decorateCount + " lượt trang trí! Toàn máy chủ được x"
                        + multiplier + " EXP trong " + hours + " giờ!");
    }

    private int getItemQuantity(Player player, int itemId) {
        Item item = InventoryService.gI().findItemBag(player, itemId);
        return item != null ? item.quantity : 0;
    }

    private String formatReq(String name, int current, int required) {
        String color = current >= required ? ConstFont.BOLD_BLUE : ConstFont.BOLD_RED;
        return color + name + " " + current + "/" + required + "\n";
    }
}
