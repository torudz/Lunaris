 package nro.models.services;

 import java.util.ArrayList;
 import java.util.List;
 import nro.models.data.LocalManager;
 import nro.models.data.LocalResultSet;
 import nro.models.database.MrBlue;
 import nro.models.network.Message;
 import nro.models.player.Player;
 import nro.models.utils.Logger;
 import nro.models.utils.Util;
 import org.json.simple.JSONArray;
 import org.json.simple.JSONValue;

 public class TopRaceService {
     private static final long CACHE_MS = 3_000L;
     private static final int TOP_LIMIT = 100;

     private static TopRaceService instance;

     private record TopEntry(int playerId, String name, short head, short body, short leg, String info1, String info2) {}
     private record Appearance(short head, short body, short leg) {}

     private List<TopEntry> topPower = new ArrayList<>();
     private List<TopEntry> topTask = new ArrayList<>();
     private List<TopEntry> topNap = new ArrayList<>();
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
                 + "ORDER BY sm DESC LIMIT " + TOP_LIMIT;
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
                + "ORDER BY tid DESC, tidx DESC, tcnt DESC LIMIT " + TOP_LIMIT;
        LocalResultSet rs = null;
        try {
            rs = LocalManager.executeQuery(sql);
             while (rs.next()) {
                 int playerId = rs.getInt("id");
                 short fallbackHead = (short) rs.getInt("head");
                 int gender = rs.getInt("gender");
                 Appearance appearance = loadAppearance(playerId, fallbackHead, gender);
                 JSONArray taskArr = (JSONArray) JSONValue.parse(rs.getString("data_task"));
                 int tid = taskArr != null && taskArr.size() > 0 ? Integer.parseInt(taskArr.get(0).toString()) : 0;
                 int tidx = taskArr != null && taskArr.size() > 1 ? Integer.parseInt(taskArr.get(1).toString()) : 0;
                 int tcnt = taskArr != null && taskArr.size() > 2 ? Integer.parseInt(taskArr.get(2).toString()) : 0;
                 list.add(new TopEntry(playerId, rs.getString("name"), appearance.head(), appearance.body(), appearance.leg(),
                         "NV " + tid + " - Bước " + tidx, "Tiến độ: " + tcnt));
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
                + "ORDER BY a.tongnap DESC LIMIT " + TOP_LIMIT;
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
     public int distributeRewards() {
         if (!nro.models.event.EventManager.isTopRaceEnded()) {
             Logger.log(TopRaceService.class.getSimpleName() + ": chưa chốt thưởng vì TOP_RACE chưa hết hạn.\n");
             return 0;
         }
         int inserted = 0;
         inserted += insertRewardsForList("POWER", loadTopPower());
         inserted += insertRewardsForList("TASK", loadTopTask());
         inserted += insertRewardsForList("NAP", loadTopNap());
         if (inserted > 0) {
             Service.gI().sendThongBaoAllPlayer("Đã phát thưởng Đua Top! Hãy đến gặp Whis ở 3 làng để nhận quà.");
         }
         return inserted;
     }

    private int insertRewardsForList(String raceType, List<TopEntry> list) {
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
                         + "WHERE NOT EXISTS (SELECT 1 FROM top_race_rewards WHERE player_id = ? AND race_type = ?)",
                         e.playerId(), raceType, rank, qty, e.playerId(), raceType);
                 count += affected;
            } catch (Exception ex) {
                Logger.logException(TopRaceService.class, ex);
            }
        }
        return count;
    }

    public void claimRewards(Player player) {
         if (!nro.models.event.EventManager.isTopRaceEnded()) {
             Service.gI().sendThongBao(player, "Sự kiện Đua Top chưa kết thúc, chưa thể nhận quà.");
             return;
         }
        LocalResultSet rs = null;
        int claimedCount = 0;
        int skippedFull = 0;
        try {
            rs = LocalManager.executeQuery(
                    "SELECT id, item_id, quantity, options_json FROM top_race_rewards WHERE player_id = ? AND claimed = 0 ORDER BY id",
                    player.id);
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
                InventoryService.gI().addItemBag(player, item);
                LocalManager.executeUpdate("UPDATE top_race_rewards SET claimed = 1 WHERE id = ?", rewardId);
                claimedCount++;
            }
        } catch (Exception e) {
            Logger.logException(TopRaceService.class, e);
        } finally {
            if (rs != null) {
                rs.dispose();
            }
        }
        if (claimedCount > 0) {
            InventoryService.gI().sendItemBags(player);
            Service.gI().sendThongBao(player, "Bạn đã nhận " + claimedCount + " phần quà Đua Top!");
        } else if (skippedFull > 0) {
            Service.gI().sendThongBao(player, "Hành trang không đủ chỗ trống để nhận quà Đua Top!");
        } else {
            Service.gI().sendThongBao(player, "Bạn hiện không có phần quà Đua Top nào chưa nhận.");
        }
    }
}
