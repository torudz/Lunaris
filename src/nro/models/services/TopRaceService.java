 package nro.models.services;

 import java.util.ArrayList;
 import java.util.List;
 import java.util.HashMap;
 import java.util.Map;
 import java.sql.Timestamp;
 import java.time.format.DateTimeFormatter;
 import nro.models.data.LocalManager;
 import nro.models.data.LocalResultSet;
 import nro.models.database.MrBlue;
 import nro.models.network.Message;
 import nro.models.player.Player;
import nro.models.server.Manager;
import nro.models.task.SubTaskMain;
import nro.models.task.TaskMain;
 import nro.models.utils.Logger;
 import nro.models.utils.Util;
 import org.json.simple.JSONArray;
 import org.json.simple.JSONValue;

 public class TopRaceService {
     private static final long CACHE_MS = 3_000L;
     private static final int TOP_LIMIT = 100;
     private static final int LOGIN_ANNOUNCE_LIMIT = 10;
     private static final DateTimeFormatter SCHEDULE_FORMAT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

     private static TopRaceService instance;

     private record TopEntry(int playerId, String name, short head, short body, short leg, String info1, String info2) {}
     private record Appearance(short head, short body, short leg) {}

     public record Schedule(Timestamp startAt, Timestamp endAt, Timestamp claimUntil, Timestamp now) {
         public boolean valid() {
             return startAt != null && endAt != null && claimUntil != null
                     && startAt.before(endAt) && endAt.before(claimUntil);
         }
         public boolean active() { return valid() && !now.before(startAt) && now.before(endAt); }
         public boolean ended() { return valid() && !now.before(endAt); }
         public boolean canClaim() { return ended() && now.before(claimUntil); }
     }

     public Schedule getSchedule() {
         LocalResultSet rs = null;
         try {
             rs = LocalManager.executeQuery("SELECT start_at, end_at, claim_until, NOW() AS db_now "
                     + "FROM top_race_schedule WHERE id = 1");
             if (rs.next()) {
                 return new Schedule(rs.getTimestamp("start_at"), rs.getTimestamp("end_at"),
                         rs.getTimestamp("claim_until"), rs.getTimestamp("db_now"));
             }
         } catch (Exception e) {
             Logger.logException(TopRaceService.class, e);
         } finally {
             if (rs != null) {
                 rs.dispose();
             }
         }
         return null;
     }

     public boolean isRaceActive() {
         Schedule schedule = getSchedule();
         return schedule != null && schedule.active();
     }

     public String describeSchedule(Schedule schedule) {
         if (schedule == null || !schedule.valid()) {
             return "Sự kiện Đua Top chưa được cấu hình thời gian.";
         }
         String status;
         if (schedule.now().before(schedule.startAt())) {
             status = "Sắp bắt đầu: còn " + remaining(schedule.now(), schedule.startAt());
         } else if (!schedule.ended()) {
             status = "Đang diễn ra: còn " + remaining(schedule.now(), schedule.endAt());
         } else if (schedule.canClaim()) {
             status = "Đã kết thúc: còn " + remaining(schedule.now(), schedule.claimUntil()) + " để nhận quà";
         } else {
             status = "Đã hết hạn nhận quà";
         }
         return "Sự kiện Đua Top\nBắt đầu: " + schedule.startAt().toLocalDateTime().format(SCHEDULE_FORMAT)
                 + "\nKết thúc: " + schedule.endAt().toLocalDateTime().format(SCHEDULE_FORMAT)
                 + "\nHạn nhận quà: " + schedule.claimUntil().toLocalDateTime().format(SCHEDULE_FORMAT)
                 + "\n" + status;
     }

     private String remaining(Timestamp now, Timestamp target) {
         long minutes = Math.max(0, (target.getTime() - now.getTime() + 59_999) / 60_000);
         long days = minutes / 1_440;
         long hours = minutes % 1_440 / 60;
         long mins = minutes % 60;
         return (days > 0 ? days + " ngày " : "") + hours + " giờ " + mins + " phút";
     }

     private List<TopEntry> topPower = new ArrayList<>();
     private List<TopEntry> topTask = new ArrayList<>();
     private List<TopEntry> topNap = new ArrayList<>();
     private Map<Long, String> loginRankLabels = Map.of();
     private long lastLoginRankLoad;
     private long lastPowerLoad;
     private long lastTaskLoad;
     private long lastNapLoad;


     public static TopRaceService gI() {
         if (instance == null) {
             instance = new TopRaceService();
         }
         return instance;
     }

     private Appearance loadAppearance(int playerId, short fallbackHead, int gender) {
         try {
             Player rankedPlayer = MrBlue.loadById(playerId);
             if (rankedPlayer != null) {
                 return new Appearance(rankedPlayer.getHead(), rankedPlayer.getBody(), rankedPlayer.getLeg());
             }
         } catch (Exception e) {
             Logger.logException(TopRaceService.class, e);
         }
         return new Appearance(fallbackHead, defaultBody(gender), defaultLeg(gender));
     }

     public void showTopPower(Player player) {
         sendTop(player, "Top Sức Mạnh", getTopPower());
     }

     public void showTopTask(Player player) {
         sendTop(player, "Top Nhiệm Vụ", getTopTask());
     }

     public void showTopNap(Player player) {
         sendTop(player, "Top Nạp", getTopNap());
     }

     /** Chỉ thông báo thứ hạng khi lịch Đua Top đang chạy. */
     public void announceRankedLogin(Player player) {
         Schedule schedule = getSchedule();
         if (schedule == null || !schedule.active() || player.isAdmin()) {
             return;
         }
         String labels = getLoginRankLabels().get(player.id);
         if (labels != null) {
             Service.gI().sendThongBaoAllPlayer(labels + " " + player.name
                     + " vừa đăng nhập vào server");
         }
     }

     private synchronized Map<Long, String> getLoginRankLabels() {
         if (!Util.canDoWithTime(lastLoginRankLoad, CACHE_MS)) {
             return loginRankLabels;
         }
         Map<Long, StringBuilder> labels = new HashMap<>();
         appendLoginRanks(labels, "Sức mạnh",
                 "SELECT p.id FROM player p JOIN account a ON a.id = p.account_id "
                 + "WHERE a.is_admin = 0 AND a.admin = 0 AND a.ban = 0 "
                 + "ORDER BY CAST(JSON_UNQUOTE(JSON_EXTRACT(p.data_point, '$[1]')) AS UNSIGNED) DESC, p.id ASC");
         appendLoginRanks(labels, "Nhiệm vụ",
                 "SELECT p.id FROM player p JOIN account a ON a.id = p.account_id "
                 + "WHERE a.is_admin = 0 AND a.admin = 0 AND a.ban = 0 "
                 + "ORDER BY CAST(JSON_UNQUOTE(JSON_EXTRACT(p.data_task, '$[0]')) AS UNSIGNED) DESC, "
                 + "CAST(JSON_UNQUOTE(JSON_EXTRACT(p.data_task, '$[1]')) AS UNSIGNED) DESC, "
                 + "CAST(JSON_UNQUOTE(JSON_EXTRACT(p.data_task, '$[2]')) AS UNSIGNED) DESC, p.id ASC");
         appendLoginRanks(labels, "Nạp",
                 "SELECT p.id FROM player p JOIN account a ON a.id = p.account_id "
                 + "WHERE a.is_admin = 0 AND a.admin = 0 AND a.ban = 0 AND a.tongnap > 0 "
                 + "ORDER BY a.tongnap DESC, p.id ASC");
         Map<Long, String> snapshot = new HashMap<>();
         labels.forEach((id, value) -> snapshot.put(id, value.toString()));
         loginRankLabels = Map.copyOf(snapshot);
         lastLoginRankLoad = System.currentTimeMillis();
         return loginRankLabels;
     }

     private void appendLoginRanks(Map<Long, StringBuilder> labels, String topName, String query) {
         LocalResultSet rs = null;
         try {
             rs = LocalManager.executeQuery(query + " LIMIT " + LOGIN_ANNOUNCE_LIMIT);
             int rank = 0;
             while (rs.next()) {
                 rank++;
                 StringBuilder playerLabels = labels.computeIfAbsent((long) rs.getInt("id"),
                         ignored -> new StringBuilder());
                 if (!playerLabels.isEmpty()) {
                     playerLabels.append(' ');
                     }
                 playerLabels.append("[Top ").append(rank).append(' ').append(topName).append(']');
             }
         } catch (Exception e) {
             Logger.logException(TopRaceService.class, e);
         } finally {
             if (rs != null) {
                 rs.dispose();
             }
         }
     }

     private synchronized List<TopEntry> getTopPower() {
         if (Util.canDoWithTime(lastPowerLoad, CACHE_MS)) {
             topPower = loadTopPower();
             lastPowerLoad = System.currentTimeMillis();
         }
         return topPower;
     }

     private synchronized List<TopEntry> getTopTask() {
         if (Util.canDoWithTime(lastTaskLoad, CACHE_MS)) {
             topTask = loadTopTask();
             lastTaskLoad = System.currentTimeMillis();
         }
         return topTask;
     }

     private synchronized List<TopEntry> getTopNap() {
         if (Util.canDoWithTime(lastNapLoad, CACHE_MS)) {
             topNap = loadTopNap();
             lastNapLoad = System.currentTimeMillis();
         }
         return topNap;
     }

     private List<TopEntry> loadTopPower() {
         List<TopEntry> list = new ArrayList<>();
         String sql = "SELECT p.id, p.name, p.head, p.gender, p.data_point, "
                 + "CAST(JSON_UNQUOTE(JSON_EXTRACT(p.data_point, '$[1]')) AS UNSIGNED) AS sm "
                 + "FROM player p JOIN account a ON a.id = p.account_id "
                 + "WHERE a.is_admin = 0 AND a.admin = 0 AND a.ban = 0 "
                 + "ORDER BY sm DESC, p.id ASC LIMIT " + TOP_LIMIT;
         LocalResultSet rs = null;
         try {
             rs = LocalManager.executeQuery(sql);
             while (rs.next()) {
                 int playerId = rs.getInt("id");
                 long sm = ((Number) rs.getObject("sm")).longValue();
                 short fallbackHead = (short) rs.getInt("head");
                 int gender = rs.getInt("gender");
                 Appearance appearance = loadAppearance(playerId, fallbackHead, gender);
                 list.add(new TopEntry(playerId, rs.getString("name"), appearance.head(), appearance.body(), appearance.leg(),
                         "SM: " + Util.numberToMoney(sm), ""));
             }
        } catch (Exception e) {
            Logger.logException(TopRaceService.class, e);
        } finally {
            if (rs != null) {
                rs.dispose();
            }
        }
        return list;
    }

    private List<TopEntry> loadTopTask() {
        List<TopEntry> list = new ArrayList<>();
        String sql = "SELECT p.id, p.name, p.head, p.gender, p.data_task, "
                + "CAST(JSON_UNQUOTE(JSON_EXTRACT(p.data_task, '$[0]')) AS UNSIGNED) AS tid, "
                + "CAST(JSON_UNQUOTE(JSON_EXTRACT(p.data_task, '$[1]')) AS UNSIGNED) AS tidx, "
                + "CAST(JSON_UNQUOTE(JSON_EXTRACT(p.data_task, '$[2]')) AS UNSIGNED) AS tcnt "
                + "FROM player p JOIN account a ON a.id = p.account_id "
                + "WHERE a.is_admin = 0 AND a.admin = 0 AND a.ban = 0 "
                + "ORDER BY tid DESC, tidx DESC, tcnt DESC, p.id ASC LIMIT " + TOP_LIMIT;
        LocalResultSet rs = null;
        try {
            rs = LocalManager.executeQuery(sql);
             while (rs.next()) {
                 int playerId = rs.getInt("id");
                 short fallbackHead = (short) rs.getInt("head");
                 int gender = rs.getInt("gender");
                 JSONArray taskArr = (JSONArray) JSONValue.parse(rs.getString("data_task"));
                 int tid = taskArr != null && taskArr.size() > 0 ? Integer.parseInt(taskArr.get(0).toString()) : 0;
                 int tidx = taskArr != null && taskArr.size() > 1 ? Integer.parseInt(taskArr.get(1).toString()) : 0;
                 int tcnt = taskArr != null && taskArr.size() > 2 ? Integer.parseInt(taskArr.get(2).toString()) : 0;
                 Player rankedPlayer = null;
                 try {
                     rankedPlayer = MrBlue.loadById(playerId);
                 } catch (Exception e) {
                     Logger.logException(TopRaceService.class, e);
                 }
                 Appearance appearance = rankedPlayer != null
                         ? new Appearance(rankedPlayer.getHead(), rankedPlayer.getBody(), rankedPlayer.getLeg())
                         : new Appearance(fallbackHead, defaultBody(gender), defaultLeg(gender));
                 TaskMain task = rankedPlayer != null && rankedPlayer.playerTask != null
                         && rankedPlayer.playerTask.taskMain != null && rankedPlayer.playerTask.taskMain.id == tid
                         ? rankedPlayer.playerTask.taskMain : null;
                 if (task == null) {
                     for (TaskMain template : Manager.TASKS) {
                         if (template.id == tid) {
                             task = template;
                             break;
                         }
                     }
                 }
                 String taskName = task != null ? task.name : "NV " + tid;
                 String stepInfo = "Bước " + tidx + " (" + tcnt + ")";
                 if (task != null && tidx >= 0 && tidx < task.subTasks.size()) {
                     SubTaskMain step = task.subTasks.get(tidx);
                     stepInfo = step.name + " (" + tcnt
                             + (step.maxCount > 0 ? "/" + step.maxCount : "") + ")";
                 }
                 list.add(new TopEntry(playerId, rs.getString("name"), appearance.head(), appearance.body(), appearance.leg(),
                         taskName, stepInfo));
             }
        } catch (Exception e) {
            Logger.logException(TopRaceService.class, e);
        } finally {
            if (rs != null) {
                rs.dispose();
            }
        }
        return list;
    }

    private List<TopEntry> loadTopNap() {
        List<TopEntry> list = new ArrayList<>();
        String sql = "SELECT p.id, p.name, p.head, p.gender, a.tongnap "
                + "FROM player p JOIN account a ON a.id = p.account_id "
                + "WHERE a.is_admin = 0 AND a.admin = 0 AND a.ban = 0 AND a.tongnap > 0 "
                + "ORDER BY a.tongnap DESC, p.id ASC LIMIT " + TOP_LIMIT;
        LocalResultSet rs = null;
        try {
            rs = LocalManager.executeQuery(sql);
             while (rs.next()) {
                 int playerId = rs.getInt("id");
                 long nap = ((Number) rs.getObject("tongnap")).longValue();
                 short fallbackHead = (short) rs.getInt("head");
                 int gender = rs.getInt("gender");
                 Appearance appearance = loadAppearance(playerId, fallbackHead, gender);
                 list.add(new TopEntry(playerId, rs.getString("name"), appearance.head(), appearance.body(), appearance.leg(),
                         "Nạp: " + Util.numberToMoney(nap) + "đ", ""));
             }
        } catch (Exception e) {
            Logger.logException(TopRaceService.class, e);
        } finally {
            if (rs != null) {
                rs.dispose();
            }
        }
        return list;
    }

    private void sendTop(Player player, String title, List<TopEntry> list) {
        Message msg = null;
        try {
            msg = new Message(-96);
            msg.writer().writeByte(0);
            msg.writer().writeUTF(title);
            msg.writer().writeByte(list.size());
            for (int i = 0; i < list.size(); i++) {
                TopEntry e = list.get(i);
                msg.writer().writeInt(i + 1);
                msg.writer().writeInt(e.playerId());
                msg.writer().writeShort(e.head());
                if (player.getSession().version > 214) {
                    msg.writer().writeShort(-1);
                }
                msg.writer().writeShort(e.body());
                msg.writer().writeShort(e.leg());
                msg.writer().writeUTF(e.name());
                msg.writer().writeUTF(e.info1());
                msg.writer().writeUTF(e.info2());
            }
            player.sendMessage(msg);
        } catch (Exception e) {
            Logger.logException(TopRaceService.class, e);
        } finally {
            if (msg != null) {
                msg.cleanup();
            }
        }
    }

    private short defaultBody(int gender) {
        return switch (gender) {
            case 0 -> 14;
            case 1 -> 10;
            default -> 16;
        };
    }

    private short defaultLeg(int gender) {
        return switch (gender) {
            case 0 -> 15;
            case 1 -> 11;
            default -> 17;
        };
    }

    // ---- Phát & nhận thưởng Đua Top (lưu bảng top_race_rewards, hoạt động cả online/offline) ----
     public synchronized int distributeRewards() {
         Schedule schedule = getSchedule();
         if (schedule == null || !schedule.canClaim()) {
             Logger.log(TopRaceService.class.getSimpleName()
                     + ": chỉ chốt thưởng từ lúc kết thúc đến trước hạn nhận quà.\n");
             return 0;
         }
         int inserted = 0;
         inserted += insertRewardsForList("POWER", loadTopPower(), schedule);
         inserted += insertRewardsForList("TASK", loadTopTask(), schedule);
         inserted += insertRewardsForList("NAP", loadTopNap(), schedule);
         if (inserted > 0) {
             Service.gI().sendThongBaoAllPlayer("Đã phát thưởng Đua Top! Hãy đến gặp Whis ở 3 làng để nhận quà.");
         }
         return inserted;
     }

    private int insertRewardsForList(String raceType, List<TopEntry> list, Schedule schedule) {
        int count = 0;
        for (int i = 0; i < list.size(); i++) {
            int rank = i + 1;
            TopEntry e = list.get(i);
            // shortcut: cấu hình quà mẫu (Thỏi vàng 457 theo hạng); chỉnh trực tiếp ở đây khi chốt giải
            int qty = switch (rank) {
                case 1 -> 50;
                case 2 -> 30;
                case 3 -> 20;
                default -> 10;
            };
            try {
                 int affected = LocalManager.executeUpdate(
                         "INSERT INTO top_race_rewards (player_id, race_type, rank_pos, item_id, quantity, options_json) "
                         + "SELECT ?, ?, ?, 457, ?, '[[86,0]]' FROM dual "
                         + "WHERE NOT EXISTS (SELECT 1 FROM top_race_rewards WHERE player_id = ? "
                         + "AND race_type = ? AND created_at >= ? AND created_at < ?)",
                         e.playerId(), raceType, rank, qty, e.playerId(), raceType,
                         schedule.endAt(), schedule.claimUntil());
                 count += affected;
            } catch (Exception ex) {
                Logger.logException(TopRaceService.class, ex);
            }
        }
        return count;
    }

    public void claimRewards(Player player) {
         Schedule schedule = getSchedule();
         if (schedule == null || !schedule.canClaim()) {
             Service.gI().sendThongBao(player, "Chưa đến thời gian hoặc đã hết hạn nhận quà Đua Top.");
             return;
         }
        LocalResultSet rs = null;
        int claimedCount = 0;
        int skippedFull = 0;
        int failedClaim = 0;
        synchronized (RewardClaimService.lockFor(player.id)) {
        try {
            rs = LocalManager.executeQuery(
                    "SELECT id, item_id, quantity, options_json FROM top_race_rewards "
                    + "WHERE player_id = ? AND race_type IN ('POWER', 'TASK', 'NAP') "
                    + "AND claimed = 0 AND created_at >= ? AND created_at < ? ORDER BY id",
                    player.id, schedule.endAt(), schedule.claimUntil());
            while (rs.next()) {
                int rewardId = rs.getInt("id");
                int itemId = rs.getInt("item_id");
                int quantity = rs.getInt("quantity");
                String optsJson = rs.getString("options_json");

                if (InventoryService.gI().getCountEmptyBag(player) <= 0) {
                    skippedFull++;
                    break;
                }
                nro.models.item.Item item = ItemService.gI().createNewItem((short) itemId, quantity);
                if (optsJson != null && !optsJson.isBlank()) {
                    JSONArray arr = (JSONArray) JSONValue.parse(optsJson);
                    if (arr != null) {
                        for (Object o : arr) {
                            JSONArray pair = (JSONArray) o;
                            if (pair != null && pair.size() >= 2) {
                                item.itemOptions.add(new nro.models.item.Item.ItemOption(
                                        Integer.parseInt(pair.get(0).toString()),
                                        Integer.parseInt(pair.get(1).toString())));
                            }
                        }
                    }
                }
                if (RewardClaimService.claimItem(player, rewardId, item)) {
                    claimedCount++;
                } else {
                    failedClaim++;
                    break;
                }
            }
        } catch (Exception e) {
            Logger.logException(TopRaceService.class, e);
        } finally {
            if (rs != null) {
                rs.dispose();
            }
        }
        }
        if (claimedCount > 0) {
            InventoryService.gI().sendItemBags(player);
            Service.gI().sendThongBao(player, "Bạn đã nhận " + claimedCount + " phần quà Đua Top!");
        } else if (skippedFull > 0) {
            Service.gI().sendThongBao(player, "Hành trang không đủ chỗ trống để nhận quà Đua Top!");
        } else if (failedClaim > 0) {
            Service.gI().sendThongBao(player, "Không thể nhận quà này, hãy thử mở lại tại Whis.");
        } else {
            Service.gI().sendThongBao(player, "Bạn hiện không có phần quà Đua Top nào chưa nhận.");
        }
    }
}
