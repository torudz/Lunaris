package nro.models.npc_list;

import nro.models.data.LocalManager;
import nro.models.data.LocalResultSet;
import nro.models.item.Item;
import nro.models.item.Item.ItemOption;
import nro.models.npc.Npc;
import nro.models.player.Player;
import nro.models.services.InventoryService;
import nro.models.services.ItemService;
import nro.models.services.PetService;
import nro.models.services.Service;
import nro.models.utils.Logger;
import org.json.simple.JSONArray;
import org.json.simple.JSONObject;
import org.json.simple.JSONValue;

import java.sql.Timestamp;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class ToriBot extends Npc {

    private static final DateTimeFormatter DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm:ss");
    private static final long CACHE_TTL_MS = 5000L;
    private static volatile List<VipConfig> cachedConfigs = new ArrayList<>();
    private static volatile long lastLoadTime = 0L;

    public static class VipConfig {
        public final int vipLevel;
        public final String name;
        public final int cost;
        public final int vipDays;
        public final int maxPurchase;
        public final boolean givePet;
        public final LocalDateTime startDate;
        public final LocalDateTime endDate;
        public final String menuDesc;
        public final String itemsJson;

        public VipConfig(int vipLevel, String name, int cost, int vipDays, int maxPurchase,
                         boolean givePet, LocalDateTime startDate, LocalDateTime endDate,
                         String menuDesc, String itemsJson) {
            this.vipLevel = vipLevel;
            this.name = name;
            this.cost = cost;
            this.vipDays = vipDays;
            this.maxPurchase = maxPurchase;
            this.givePet = givePet;
            this.startDate = startDate;
            this.endDate = endDate;
            this.menuDesc = menuDesc;
            this.itemsJson = itemsJson;
        }
    }

    public ToriBot(int mapId, int status, int cx, int cy, int tempId, int avartar) {
        super(mapId, status, cx, cy, tempId, avartar);
    }

    public static void reloadConfigs() {
        lastLoadTime = 0L;
        getVipConfigs();
    }

    private static List<VipConfig> getVipConfigs() {
        long now = System.currentTimeMillis();
        if (now - lastLoadTime < CACHE_TTL_MS && !cachedConfigs.isEmpty()) {
            return cachedConfigs;
        }
        synchronized (ToriBot.class) {
            if (now - lastLoadTime < CACHE_TTL_MS && !cachedConfigs.isEmpty()) {
                return cachedConfigs;
            }
            List<VipConfig> list = new ArrayList<>();
            LocalResultSet rs = null;
            try {
                rs = LocalManager.executeQuery(
                        "SELECT vip_level, name, cost, vip_days, max_purchase, give_pet, start_date, end_date, menu_desc, items "
                        + "FROM tori_vip WHERE is_active = 1 ORDER BY vip_level ASC");
                while (rs.next()) {
                    Timestamp startTs = rs.getTimestamp("start_date");
                    Timestamp endTs = rs.getTimestamp("end_date");
                    if (startTs == null || endTs == null) {
                        continue;
                    }
                    list.add(new VipConfig(
                            rs.getInt("vip_level"),
                            rs.getString("name"),
                            rs.getInt("cost"),
                            rs.getInt("vip_days"),
                            rs.getInt("max_purchase"),
                            toBoolean(rs.getObject("give_pet")),
                            startTs.toLocalDateTime(),
                            endTs.toLocalDateTime(),
                            rs.getString("menu_desc"),
                            rs.getString("items")
                    ));
                }
                cachedConfigs = list;
                lastLoadTime = System.currentTimeMillis();
            } catch (Exception e) {
                Logger.logException(ToriBot.class, e);
            } finally {
                if (rs != null) {
                    rs.dispose();
                }
            }
            return cachedConfigs;
        }
    }

    private static boolean toBoolean(Object val) {
        if (val instanceof Boolean b) {
            return b;
        }
        if (val instanceof Number n) {
            return n.intValue() != 0;
        }
        return false;
    }

    private static String formatCost(int cost) {
        DecimalFormatSymbols symbols = new DecimalFormatSymbols(Locale.GERMAN);
        DecimalFormat df = new DecimalFormat("#,###", symbols);
        return df.format(cost);
    }

    private static String formatRemaining(Duration remainingDuration) {
        long days = remainingDuration.toDays();
        long hours = remainingDuration.toHours() % 24;
        long minutes = remainingDuration.toMinutes() % 60;
        long seconds = remainingDuration.getSeconds() % 60;
        if (remainingDuration.isNegative() || remainingDuration.isZero()) {
            return "Mùa VIP sắp kết thúc!";
        } else if (days == 0 && hours == 0 && minutes == 0) {
            return "Còn " + seconds + " giây!";
        } else if (days == 0 && hours == 0) {
            return "Còn " + minutes + " phút " + seconds + " giây!";
        } else if (days == 0) {
            return "Còn " + hours + " giờ " + minutes + " phút " + seconds + " giây!";
        } else {
            return "Còn " + days + " ngày " + hours + " giờ " + minutes + " phút " + seconds + " giây!";
        }
    }

    @Override
    public void openBaseMenu(Player player) {
        List<VipConfig> configs = getVipConfigs();
        if (configs.isEmpty()) {
            this.createOtherMenu(player, 0, "Ngươi tìm ta có việc gì?", "Đóng");
            return;
        }

        LocalDateTime currentDateTime = LocalDateTime.now();
        LocalDateTime seasonStart = configs.get(0).startDate;
        LocalDateTime seasonEnd = configs.get(0).endDate;
        int maxPurchase = configs.get(0).maxPurchase;
        for (VipConfig cfg : configs) {
            if (cfg.startDate.isBefore(seasonStart)) {
                seasonStart = cfg.startDate;
            }
            if (cfg.endDate.isAfter(seasonEnd)) {
                seasonEnd = cfg.endDate;
            }
            if (cfg.maxPurchase > maxPurchase) {
                maxPurchase = cfg.maxPurchase;
            }
        }

        if (currentDateTime.isBefore(seasonStart) || currentDateTime.isAfter(seasonEnd)) {
            this.createOtherMenu(player, 0, "Ngươi tìm ta có việc gì?", "Đóng");
            return;
        }

        int currentPurchases = player.vipPurchaseCount;
        String vipInfoMessage = "Lưu ý: nâng cấp VIP chỉ được tối đa " + maxPurchase
                + " lần mỗi mùa (Bạn đã mua: " + currentPurchases + "/" + maxPurchase + " lần)";
        String startDateStr = seasonStart.format(DATE_TIME_FORMATTER);
        String endDateStr = seasonEnd.format(DATE_TIME_FORMATTER);
        String remainingTimeString = formatRemaining(Duration.between(currentDateTime, seasonEnd));

        String[] buttons = new String[configs.size()];
        for (int i = 0; i < configs.size(); i++) {
            buttons[i] = configs.get(i).name;
        }

        this.createOtherMenu(player, 0,
                "Trong thời gian mùa VIP diễn ra\n(Từ " + startDateStr + " đến hết " + endDateStr + ")\n"
                + "Thời gian còn lại: " + remainingTimeString + "\n"
                + "Tạo nhân vật mới sẽ được X2 Kinh nghiệm toàn mùa\n Nếu nâng cấp VIP sẽ được nhận\n nhiều ưu đãi hơn nữa.\n"
                + vipInfoMessage,
                buttons);
    }

    @Override
    public void confirmMenu(Player pl, int select) {
        if (!canOpenNpc(pl)) {
            return;
        }
        List<VipConfig> configs = getVipConfigs();
        if (configs.isEmpty()) {
            Service.gI().sendThongBao(pl, "Mùa VIP hiện không mở.");
            return;
        }

        int indexMenu = pl.idMark.getIndexMenu();
        if (indexMenu == 0) {
            if (select < 0 || select >= configs.size()) {
                return;
            }
            VipConfig cfg = configs.get(select);
            LocalDateTime now = LocalDateTime.now();
            if (now.isBefore(cfg.startDate)) {
                Service.gI().sendThongBao(pl, "Mùa VIP chưa bắt đầu (mở lúc " + cfg.startDate.format(DATE_TIME_FORMATTER) + ").");
                return;
            }
            if (now.isAfter(cfg.endDate)) {
                Service.gI().sendThongBao(pl, "Mùa VIP đã kết thúc. Bạn không thể mua VIP vào lúc này.");
                return;
            }
            createOtherMenu(pl, cfg.vipLevel,
                    cfg.menuDesc.replace("\\n", "\n"),
                    formatCost(cfg.cost) + "\nđiểm mùa [" + pl.getSession().vnd + "]",
                    "Đóng");
            return;
        }

        if (select != 0) {
            return;
        }
        for (VipConfig cfg : configs) {
            if (cfg.vipLevel == indexMenu) {
                BuyVip(pl, cfg);
                return;
            }
        }
    }

    private void BuyVip(Player pl, VipConfig cfg) {
        LocalDateTime now = LocalDateTime.now();
        if (now.isBefore(cfg.startDate)) {
            Service.gI().sendThongBao(pl, "Mùa VIP chưa bắt đầu (mở lúc " + cfg.startDate.format(DATE_TIME_FORMATTER) + ").");
            openBaseMenu(pl);
            return;
        }
        if (now.isAfter(cfg.endDate)) {
            Service.gI().sendThongBao(pl, "Mùa VIP đã kết thúc. Bạn không thể mua VIP vào lúc này.");
            openBaseMenu(pl);
            return;
        }

        if (pl.vipPurchaseCount >= cfg.maxPurchase) {
            Service.gI().sendThongBao(pl, "Bạn đã mua tối đa " + cfg.maxPurchase + " lượt VIP mùa này rồi!");
            return;
        }
        if (pl.vip >= cfg.vipLevel) {
            Service.gI().sendThongBao(pl, "Bạn đã có VIP cấp " + pl.vip + ". Bạn vẫn có thể mua gói này để nhận lại phần thưởng.");
        }

        if (pl.getSession().vnd < cfg.cost) {
            Service.gI().sendThongBao(pl, "Không đủ tiền (" + formatCost(cfg.cost) + " VND) để mua VIP!");
            return;
        }

        List<Item> rewardItems = parseItems(cfg.itemsJson);
        if (rewardItems == null) {
            Service.gI().sendThongBao(pl, "Cấu hình vật phẩm VIP bị lỗi, vui lòng báo admin!");
            return;
        }

        pl.getSession().vnd -= cfg.cost;
        if (cfg.vipLevel > pl.vip) {
            pl.vip = (byte) cfg.vipLevel;
        }
        pl.vipPurchaseCount++;

        long currentTime = System.currentTimeMillis();
        long time = (long) cfg.vipDays * 24L * 60L * 60L * 1000L;
        if (pl.timevip < currentTime) {
            pl.timevip = currentTime + time;
        } else {
            pl.timevip += time;
        }

        for (Item item : rewardItems) {
            InventoryService.gI().addItemBag(pl, item);
        }
        if (cfg.givePet && pl.pet == null) {
            PetService.gI().createNormalPet(pl);
        }
        InventoryService.gI().sendItemBags(pl);

        Service.gI().sendThongBao(pl, "Mua VIP " + cfg.vipLevel + " thành công! Bạn đã mua "
                + pl.vipPurchaseCount + "/" + cfg.maxPurchase + " lượt VIP mùa này.");
        openBaseMenu(pl);
    }

    private List<Item> parseItems(String itemsJson) {
        if (itemsJson == null || itemsJson.isBlank()) {
            return new ArrayList<>();
        }
        try {
            Object parsed = JSONValue.parse(itemsJson);
            if (!(parsed instanceof JSONArray arr)) {
                return null;
            }
            List<Item> items = new ArrayList<>();
            for (Object obj : arr) {
                if (!(obj instanceof JSONObject itemObj)) {
                    return null;
                }
                int id = ((Number) itemObj.get("id")).intValue();
                int quantity = ((Number) itemObj.get("quantity")).intValue();
                Item item = ItemService.gI().createNewItem((short) id, quantity);
                Object optsObj = itemObj.get("options");
                if (optsObj instanceof JSONArray optsArr) {
                    for (Object opt : optsArr) {
                        if (opt instanceof JSONArray pair && pair.size() >= 2) {
                            int optId = ((Number) pair.get(0)).intValue();
                            int param = ((Number) pair.get(1)).intValue();
                            item.itemOptions.add(new ItemOption(optId, param));
                        }
                    }
                }
                items.add(item);
            }
            return items;
        } catch (Exception e) {
            Logger.logException(ToriBot.class, e);
            return null;
        }
    }
}
