package nro.models.services;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.sql.Timestamp;
import java.time.format.DateTimeFormatter;
import nro.models.data.LocalManager;
import nro.models.data.LocalResultSet;
import nro.models.item.Item;
import nro.models.matches.TOP;
import nro.models.player.Player;
import nro.models.shop.ShopService;
import nro.models.utils.Logger;
import org.json.simple.JSONArray;
import org.json.simple.JSONValue;

/** Bảng xếp hạng và quà Chi Chi, cấu hình bằng chi_chi_top và chi_chi_top_reward. */
public class ChiChiTopService {

    private static final int TOP_LIMIT = 100;
    private static final ChiChiTopService INSTANCE = new ChiChiTopService();
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    public record TopDefinition(int id, String key, String name,
            Timestamp previewAt, Timestamp startAt, Timestamp endAt, Timestamp claimUntil, Timestamp now,
            boolean snapshotted, boolean finalized) {
        public boolean scheduled() {
            return startAt != null && endAt != null && claimUntil != null
                    && startAt.before(endAt) && endAt.before(claimUntil);
        }
        public boolean started() { return scheduled() && !now.before(startAt); }
        public boolean visible() {
            if (!scheduled()) {
                return false;
            }
            Timestamp visibleAt = previewAt != null && previewAt.before(startAt) ? previewAt : startAt;
            return !now.before(visibleAt);
        }
        public boolean ended() { return scheduled() && !now.before(endAt); }
        public boolean claimExpired() { return scheduled() && !now.before(claimUntil); }
        public boolean canClaim() { return ended() && finalized && !claimExpired(); }
        public long secondsUntil(Timestamp time) {
            return Math.max(0, (time.getTime() - now.getTime()) / 1000);
        }
    }
    public record PendingReward(int topId, String topKey, int rank) { }
    private record Reward(int fromRank, int toRank, int itemId, int quantity, String optionsJson) { }
    private record ChestContext(PendingReward reward, List<Integer> rewardIds) { }
    private final Map<Long, ChestContext> openChests = new ConcurrentHashMap<>();

    public static ChiChiTopService gI() {
        return INSTANCE;
    }

    public List<TopDefinition> getTops() {
        List<TopDefinition> result = new ArrayList<>();
        LocalResultSet rs = null;
        try {
            rs = LocalManager.executeQuery("SELECT id, top_key, name, "
                    + "preview_at, start_at, end_at, claim_until, NOW() AS db_now, "
                    + "(snapshot_at IS NOT NULL) AS snapshotted, "
                    + "(finalized_at IS NOT NULL) AS finalized "
                    + "FROM chi_chi_top WHERE enabled = 1 ORDER BY sort_order, id");
            while (rs.next()) {
                String key = rs.getString("top_key");
                if (!key.matches("[a-zA-Z0-9_]{1,16}")) {
                    continue;
                }
                result.add(new TopDefinition(rs.getInt("id"), key, rs.getString("name"),
                        rs.getTimestamp("preview_at"),
                        rs.getTimestamp("start_at"), rs.getTimestamp("end_at"),
                        rs.getTimestamp("claim_until"), rs.getTimestamp("db_now"),
                        rs.getInt("snapshotted") != 0,
                        rs.getInt("finalized") != 0));
            }
        } catch (Exception e) {
            Logger.logException(ChiChiTopService.class, e);
        } finally {
            if (rs != null) {
                rs.dispose();
            }
        }
        return result;
    }

    public List<TopDefinition> getVisibleTops() {
        if (TopRaceService.gI().isRaceActive()) {
            return List.of();
        }
        return getTops().stream().filter(TopDefinition::visible).toList();
    }

    public String[] getBaseMenuLabels(List<TopDefinition> tops, boolean showClaim) {
        String[] labels = new String[tops.size() + (showClaim ? 3 : 2)];
        for (int i = 0; i < tops.size(); i++) {
            labels[i] = "Top\n" + tops.get(i).name();
        }
        int next = tops.size();
        if (showClaim) {
            labels[next++] = "Nhận quà top";
        }
        labels[next++] = "Cửa hàng";
        labels[next] = "Đóng";
        return labels;
    }

    public String describeSchedule(TopDefinition top) {
        String title = "Sự kiện đua top " + top.name() + " nhận quà khủng";
        if (!top.scheduled()) {
            return title + "\nChưa cấu hình đủ thời gian bắt đầu, kết thúc và nhận quà.";
        }
        String status;
        if (!top.started()) {
            status = "Bắt đầu sau: " + formatRemaining(top.secondsUntil(top.startAt()));
        } else if (!top.ended()) {
            status = "Kết thúc và trao giải sau: " + formatRemaining(top.secondsUntil(top.endAt()));
        } else if (!top.finalized()) {
            status = "Đã kết thúc, đang chốt kết quả";
        } else {
            status = "Đã kết thúc và trao giải";
        }
        String claimTime = top.claimExpired() ? "Đã hết hạn nhận giải"
                : "Hạn chót nhận giải: " + top.claimUntil().toLocalDateTime().format(DATE_FORMAT)
                + " (còn " + formatRemaining(top.secondsUntil(top.claimUntil())) + ")";
        return title + "\nBắt đầu: " + top.startAt().toLocalDateTime().format(DATE_FORMAT)
                + "\nKết thúc: " + top.endAt().toLocalDateTime().format(DATE_FORMAT)
                + "\n" + status + "\n" + claimTime
                + "\nĐến gặp Chi Chi để nhận giải nhé"
                + "\nChi tiết xem tại diễn đàn, Fanpage";
    }

    private String formatRemaining(long seconds) {
        if (seconds < 60) {
            return "dưới 1 phút";
        }
        long days = seconds / 86_400;
        long hours = seconds % 86_400 / 3_600;
        long minutes = seconds % 3_600 / 60;
        return (days > 0 ? days + " ngày " : "") + hours + " giờ " + minutes + " phút";
    }

    public void handleTopMenu(Player player, TopDefinition top, int select) {
        if (!top.started() || TopRaceService.gI().isRaceActive()) {
            return;
        }
        switch (select) {
            case 0 -> Service.gI().showListTop(player, loadTop(top));
            case 1 -> Service.gI().sendThongBao(player,
                    "Bạn có " + getScore(player, top) + " điểm " + top.name() + ".");
            default -> { }
        }
    }

    private int getScore(Player player, TopDefinition top) {
        return getStoredScore(player, top);
    }

    private int getStoredScore(Player player, TopDefinition top) {
        LocalResultSet rs = null;
        try {
            rs = LocalManager.executeQuery("SELECT score FROM chi_chi_top_score WHERE top_id = ? AND player_id = ?",
                    top.id(), player.id);
            return rs.next() ? rs.getInt("score") : 0;
        } catch (Exception e) {
            Logger.logException(ChiChiTopService.class, e);
            return 0;
        } finally {
            if (rs != null) {
                rs.dispose();
            }
        }
    }

    /** Cộng điểm theo ID; mỗi top/người chơi có một số điểm độc lập. */
    public boolean addScore(int topId, Player player, int amount) {
        if (player == null || player.isAdmin() || amount <= 0) {
            return false;
        }
        try {
            return LocalManager.executeUpdate(
                    "INSERT INTO chi_chi_top_score (top_id, player_id, score) "
                    + "SELECT id, ?, ? FROM chi_chi_top WHERE id = ? AND enabled = 1 "
                    + "AND finalized_at IS NULL AND snapshot_at IS NULL "
                    + "AND start_at IS NOT NULL AND start_at <= NOW() "
                    + "AND end_at > NOW() AND claim_until > end_at "
                    + "AND EXISTS (SELECT 1 FROM player p JOIN account a ON a.id = p.account_id "
                    + "WHERE p.id = ? AND a.is_admin = 0 AND a.admin = 0 AND a.ban = 0) "
                    + "AND NOT EXISTS (SELECT 1 FROM top_race_schedule r "
                    + "WHERE r.id = 1 AND r.start_at <= NOW() AND r.end_at > NOW()) "
                    + "ON DUPLICATE KEY UPDATE score = score + VALUES(score)",
                    player.id, amount, topId, player.id) > 0;
        } catch (Exception e) {
            Logger.logException(ChiChiTopService.class, e);
            return false;
        }
    }

    /** Cộng điểm theo mã top, tiện dùng trong mã xử lý hoạt động sự kiện. */
    public boolean addScore(String topKey, Player player, int amount) {
        if (player == null || player.isAdmin() || amount <= 0) {
            return false;
        }
        try {
            return LocalManager.executeUpdate(
                    "INSERT INTO chi_chi_top_score (top_id, player_id, score) "
                    + "SELECT id, ?, ? FROM chi_chi_top WHERE top_key = ? AND enabled = 1 "
                    + "AND finalized_at IS NULL AND snapshot_at IS NULL "
                    + "AND start_at IS NOT NULL AND start_at <= NOW() "
                    + "AND end_at > NOW() AND claim_until > end_at "
                    + "AND EXISTS (SELECT 1 FROM player p JOIN account a ON a.id = p.account_id "
                    + "WHERE p.id = ? AND a.is_admin = 0 AND a.admin = 0 AND a.ban = 0) "
                    + "AND NOT EXISTS (SELECT 1 FROM top_race_schedule r "
                    + "WHERE r.id = 1 AND r.start_at <= NOW() AND r.end_at > NOW()) "
                    + "ON DUPLICATE KEY UPDATE score = score + VALUES(score)",
                    player.id, amount, topKey, player.id) > 0;
        } catch (Exception e) {
            Logger.logException(ChiChiTopService.class, e);
            return false;
        }
    }

    private List<TOP> loadTop(TopDefinition top) {
        return loadTop(top, false);
    }

    private List<TOP> loadTop(TopDefinition top, boolean strict) {
        List<TOP> result = new ArrayList<>();
        LocalResultSet rs = null;
        try {
            rs = top.snapshotted()
                    ? LocalManager.executeQuery("SELECT r.player_id AS id, r.score FROM chi_chi_top_result r "
                            + "JOIN player p ON p.id = r.player_id JOIN account a ON a.id = p.account_id "
                            + "WHERE r.top_id = ? AND a.is_admin = 0 AND a.admin = 0 AND a.ban = 0 "
                            + "ORDER BY r.rank_pos LIMIT " + TOP_LIMIT, top.id())
                    : LocalManager.executeQuery("SELECT r.player_id AS id, r.score FROM chi_chi_top_score r "
                            + "JOIN player p ON p.id = r.player_id JOIN account a ON a.id = p.account_id "
                            + "WHERE r.top_id = ? AND r.score > 0 "
                            + "AND a.is_admin = 0 AND a.admin = 0 AND a.ban = 0 "
                            + "ORDER BY r.score DESC, r.player_id ASC LIMIT " + TOP_LIMIT, top.id());
            while (rs.next()) {
                int points = rs.getInt("score");
                String score = points + " điểm";
                result.add(TOP.builder().id_player(rs.getInt("id"))
                        .sk(points).info1(score).info2(score).build());
            }
        } catch (Exception e) {
            Logger.logException(ChiChiTopService.class, e);
            if (strict) {
                throw new IllegalStateException("Không tải được top " + top.key(), e);
            }
        } finally {
            if (rs != null) {
                rs.dispose();
            }
        }
        return result;
    }

    private List<TOP> snapshotTop(TopDefinition top) throws Exception {
        if (top.snapshotted()) {
            return loadTop(top, true);
        }
        List<TOP> ranking = loadTop(top, true);
        LocalManager.executeUpdate("DELETE FROM chi_chi_top_result WHERE top_id = ?", top.id());
        for (int i = 0; i < ranking.size(); i++) {
            TOP entry = ranking.get(i);
            LocalManager.executeUpdate("INSERT INTO chi_chi_top_result (top_id, rank_pos, player_id, score) "
                    + "VALUES (?, ?, ?, ?)", top.id(), i + 1, entry.getId_player(), entry.getSk());
        }
        LocalManager.executeUpdate("UPDATE chi_chi_top SET snapshot_at = NOW() "
                + "WHERE id = ? AND snapshot_at IS NULL AND start_at IS NOT NULL "
                + "AND end_at <= NOW() AND claim_until > end_at", top.id());
        return ranking;
    }

    private List<Reward> loadRewards(TopDefinition top) {
        List<Reward> result = new ArrayList<>();
        LocalResultSet rs = null;
        try {
            rs = LocalManager.executeQuery("SELECT rank_from, rank_to, item_id, quantity, options_json "
                    + "FROM chi_chi_top_reward WHERE top_id = ? ORDER BY rank_from, id", top.id());
            while (rs.next()) {
                result.add(new Reward(rs.getInt("rank_from"), rs.getInt("rank_to"),
                        rs.getInt("item_id"), rs.getInt("quantity"), rs.getString("options_json")));
            }
        } catch (Exception e) {
            Logger.logException(ChiChiTopService.class, e);
            throw new IllegalStateException("Không tải được quà top " + top.key(), e);
        } finally {
            if (rs != null) {
                rs.dispose();
            }
        }
        return result;
    }

    /** Nội dung xem thử quà theo cấu hình DB, không tạo bản ghi nhận thưởng. */
    public String describeRewardPreview(TopDefinition top, int rank) {
        StringBuilder description = new StringBuilder("EVENT #")
                .append(top.id()).append(" TOP ").append(rank)
                .append("\n").append(top.name()).append(" (").append(top.key()).append(")")
                .append("\nQuà theo cấu hình:");
        int count = 0;
        try {
            for (Reward reward : loadRewards(top)) {
                if (rank < reward.fromRank() || rank > reward.toRank()) {
                    continue;
                }
                var template = ItemService.gI().getTemplate(reward.itemId());
                description.append("\n").append(++count).append(". ")
                        .append(template == null ? "Vật phẩm #" + reward.itemId() : template.name)
                        .append(" x").append(reward.quantity());
                Object parsed = JSONValue.parse(reward.optionsJson());
                if (parsed instanceof JSONArray options) {
                    for (Object entry : options) {
                        if (entry instanceof JSONArray pair && pair.size() >= 2) {
                            int optionId = Integer.parseInt(pair.get(0).toString());
                            int param = Integer.parseInt(pair.get(1).toString());
                            description.append("\n  ").append(new Item.ItemOption(optionId, param).getOptionString());
                        }
                    }
                }
            }
        } catch (Exception e) {
            Logger.logException(ChiChiTopService.class, e);
            return description + "\nKhông đọc được cấu hình quà.";
        }
        return count == 0 ? description + "\nChưa cấu hình quà cho hạng này." : description.toString();
    }

    private Item createRewardItem(int itemId, int quantity, String optionsJson) {
        Item item = ItemService.gI().createNewItem((short) itemId, quantity);
        if (item.template == null) {
            throw new IllegalArgumentException("Vật phẩm không tồn tại: " + itemId);
        }
        Object parsed = JSONValue.parse(optionsJson);
        if (parsed instanceof JSONArray options) {
            for (Object entry : options) {
                if (entry instanceof JSONArray pair && pair.size() >= 2) {
                    item.itemOptions.add(new Item.ItemOption(
                            Integer.parseInt(pair.get(0).toString()),
                            Integer.parseInt(pair.get(1).toString())));
                }
            }
        }
        return item;
    }

    public void openPreviewRewardChest(Player player, TopDefinition top, int rank) {
        if (!player.isAdmin()) {
            return;
        }
        List<Item> items = new ArrayList<>();
        try {
            for (Reward reward : loadRewards(top)) {
                if (rank >= reward.fromRank() && rank <= reward.toRank()) {
                    items.add(createRewardItem(reward.itemId(), reward.quantity(), reward.optionsJson()));
                }
            }
            if (items.isEmpty()) {
                Service.gI().sendThongBao(player, "Chưa cấu hình quà cho EVENT #" + top.id() + " TOP " + rank + ".");
                return;
            }
            ShopService.gI().openChiChiRewardChest(player, items, true,
                    "EVENT #" + top.id() + " TOP " + rank);
        } catch (Exception e) {
            Logger.logException(ChiChiTopService.class, e);
            Service.gI().sendThongBao(player, "Không đọc được cấu hình quà top.");
        }
    }

    /** Bộ cập nhật gọi định kỳ và khi khởi động; mỗi top chỉ chốt sau end_at. */
    public synchronized int finalizeDueTops() {
        if (TopRaceService.gI().isRaceActive()) {
            return 0;
        }
        int inserted = 0;
        for (TopDefinition top : getTops()) {
            if (!top.ended() || top.finalized()) {
                continue;
            }
            try {
                List<TOP> ranking = snapshotTop(top);
                List<Reward> rewards = loadRewards(top);
                if (rewards.isEmpty()) {
                    continue;
                }
                for (Reward reward : rewards) {
                    if (reward.fromRank() < 1 || reward.toRank() < reward.fromRank()
                            || reward.itemId() < 0 || reward.itemId() > Short.MAX_VALUE
                            || reward.quantity() <= 0
                            || !(JSONValue.parse(reward.optionsJson()) instanceof JSONArray)) {
                        throw new IllegalArgumentException("Cấu hình quà không hợp lệ cho top " + top.key());
                    }
                }
                int topInserted = 0;
                for (int i = 0; i < ranking.size(); i++) {
                    int rank = i + 1;
                    int playerId = ranking.get(i).getId_player();
                    for (Reward reward : rewards) {
                        if (rank < reward.fromRank() || rank > reward.toRank()) {
                            continue;
                        }
                        topInserted += LocalManager.executeUpdate(
                                "INSERT INTO top_race_rewards "
                                + "(player_id, race_type, rank_pos, item_id, quantity, options_json) "
                                + "SELECT ?, ?, ?, ?, ?, ? FROM dual WHERE NOT EXISTS "
                                + "(SELECT 1 FROM top_race_rewards WHERE player_id = ? AND race_type = ? AND item_id = ?)",
                                playerId, raceType(top), rank, reward.itemId(), reward.quantity(), reward.optionsJson(),
                                playerId, raceType(top), reward.itemId());
                    }
                }
                LocalManager.executeUpdate("UPDATE chi_chi_top SET finalized_at = NOW() "
                        + "WHERE id = ? AND finalized_at IS NULL AND end_at <= NOW() "
                        + "AND claim_until > end_at", top.id());
                inserted += topInserted;
                Logger.success("[CHI_CHI_TOP] Đã chốt " + top.key() + " và tạo " + topInserted + " phần quà.\n");
            } catch (Exception e) {
                Logger.logException(ChiChiTopService.class, e);
            }
        }
        return inserted;
    }

    public List<PendingReward> getPendingRewards(Player player) {
        List<PendingReward> result = new ArrayList<>();
        if (TopRaceService.gI().isRaceActive()) {
            return result;
        }
        LocalResultSet rs = null;
        try {
            rs = LocalManager.executeQuery("SELECT t.id AS top_id, t.top_key, r.rank_pos "
                    + "FROM top_race_rewards r JOIN chi_chi_top t "
                    + "ON r.race_type = CONCAT('CHI_', t.top_key) "
                    + "WHERE r.player_id = ? AND r.claimed = 0 AND t.finalized_at IS NOT NULL "
                    + "AND t.claim_until > NOW() "
                    + "GROUP BY t.id, t.top_key, r.rank_pos ORDER BY t.id, r.rank_pos LIMIT 100", player.id);
            while (rs.next()) {
                result.add(new PendingReward(rs.getInt("top_id"), rs.getString("top_key"),
                        rs.getInt("rank_pos")));
            }
        } catch (Exception e) {
            Logger.logException(ChiChiTopService.class, e);
        } finally {
            if (rs != null) {
                rs.dispose();
            }
        }
        return result;
    }

    public void openRewardChest(Player player, PendingReward reward) {
        if (TopRaceService.gI().isRaceActive()) {
            Service.gI().sendThongBao(player, "Đua Top đang diễn ra, quà top Chi Chi tạm khóa.");
            return;
        }
        synchronized (RewardClaimService.lockFor(player.id)) {
        List<Item> items = new ArrayList<>();
        List<Integer> ids = new ArrayList<>();
        LocalResultSet rs = null;
        try {
            rs = LocalManager.executeQuery(
                    "SELECT r.id, r.item_id, r.quantity, r.options_json FROM top_race_rewards r "
                    + "JOIN chi_chi_top t ON r.race_type = CONCAT('CHI_', t.top_key) "
                    + "WHERE r.player_id = ? AND t.id = ? AND r.rank_pos = ? AND r.claimed = 0 "
                    + "AND t.finalized_at IS NOT NULL AND t.claim_until > NOW() ORDER BY r.id",
                    player.id, reward.topId(), reward.rank());
            while (rs.next()) {
                items.add(createRewardItem(rs.getInt("item_id"), rs.getInt("quantity"),
                        rs.getString("options_json")));
                ids.add(rs.getInt("id"));
            }
            if (items.isEmpty()) {
                openChests.remove(player.id);
                Service.gI().sendThongBao(player, "Không còn quà EVENT #" + reward.topId()
                        + " TOP " + reward.rank() + " để nhận.");
                ShopService.gI().openChiChiRewardChest(player, List.of(), false,
                        "EVENT #" + reward.topId() + " TOP " + reward.rank());
                return;
            }
            openChests.put(player.id, new ChestContext(reward, List.copyOf(ids)));
            ShopService.gI().openChiChiRewardChest(player, items, false,
                    "EVENT #" + reward.topId() + " TOP " + reward.rank());
        } catch (Exception e) {
            openChests.remove(player.id);
            Logger.logException(ChiChiTopService.class, e);
            Service.gI().sendThongBao(player, "Không mở được rương quà top.");
        } finally {
            if (rs != null) {
                rs.dispose();
            }
        }
        }
    }

    public void claimChestItem(Player player, byte type, int index) {
        if (TopRaceService.gI().isRaceActive()) {
            Service.gI().sendThongBao(player, "Đua Top đang diễn ra, quà top Chi Chi tạm khóa.");
            return;
        }
        synchronized (RewardClaimService.lockFor(player.id)) {
        ChestContext context = openChests.get(player.id);
        if (context == null) {
            Service.gI().sendThongBao(player, "Hãy mở lại rương quà tại Chi Chi.");
            return;
        }
        if (type == 1) {
            Service.gI().sendThongBao(player, "Không thể xóa quà top.");
            return;
        }
        if (type != 0 && type != 2) {
            return;
        }
        if (type == 0 && (index < 0 || index >= context.rewardIds().size())) {
            return;
        }
        List<Integer> ids = type == 2 ? context.rewardIds() : List.of(context.rewardIds().get(index));
        int claimed = 0;
        for (int rewardId : ids) {
            if (InventoryService.gI().getCountEmptyBag(player) <= 0) {
                Service.gI().sendThongBao(player, "Hành trang không đủ chỗ trống.");
                break;
            }
            LocalResultSet rs = null;
            try {
                PendingReward reward = context.reward();
                rs = LocalManager.executeQuery(
                        "SELECT r.item_id, r.quantity, r.options_json FROM top_race_rewards r "
                        + "JOIN chi_chi_top t ON r.race_type = CONCAT('CHI_', t.top_key) "
                        + "WHERE r.id = ? AND r.player_id = ? AND t.id = ? AND r.rank_pos = ? "
                        + "AND r.claimed = 0 AND t.finalized_at IS NOT NULL AND t.claim_until > NOW()",
                        rewardId, player.id, reward.topId(), reward.rank());
                if (!rs.next()) {
                    continue;
                }
                Item item = createRewardItem(rs.getInt("item_id"), rs.getInt("quantity"),
                        rs.getString("options_json"));
                if (!RewardClaimService.claimItem(player, rewardId, item)) {
                    break;
                }
                claimed++;
            } catch (Exception e) {
                Logger.logException(ChiChiTopService.class, e);
                break;
            } finally {
                if (rs != null) {
                    rs.dispose();
                }
            }
        }
        if (claimed > 0) {
            InventoryService.gI().sendItemBags(player);
            Service.gI().sendThongBao(player, "Đã nhận " + claimed + " vật phẩm từ EVENT #"
                    + context.reward().topId() + " TOP " + context.reward().rank() + ".");
        }
        openRewardChest(player, context.reward());
        }
    }

    private String raceType(TopDefinition top) {
        return "CHI_" + top.key();
    }
}
