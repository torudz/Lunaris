package nro.models.player;

import java.util.HashMap;
import java.util.Map;
import nro.models.data.LocalManager;
import nro.models.data.LocalResultSet;
import nro.models.utils.Logger;
import nro.models.utils.Util;
import org.json.simple.JSONObject;
import org.json.simple.JSONValue;

/**
 *
 * @author By Mr Blue
 * 
 */

public class ItemEvent {

    public Player player;

    public long lastTVGSTime;
    public long lastItemChuongDong;
    public long lastItemBanhQuy;
    public long lastItemCaTuyet;
    public long lastItemKeoDuong;
    public long lastItemKeoNguoiTuyet;
    public long lastItemManhVo;

    public int remainingChuongDongCount;
    public int remainingBanhQuyCount;
    public int remainingCaTuyetCount;
    public int remainingKeoDuongCount;
    public int remainingKeoNguoiTuyetCount;
    public int remainingTVGSCount;
    public int remainingManhVo;
    
    public long lastHHTime;

    public int remainingHHCount;

    public long lastBNTime;

    public int remainingBNCount;

    // Tiến độ sự kiện lưu DB theo bảng player_event_progress (tái sử dụng cho mọi event)
    public long sessionStartTime = System.currentTimeMillis();
    public int noelWishCount;
    public boolean receivedNoelWish6Ruby;
    public int noelMobKillsToday;
    public long lastNoelMobKillDay;
    private final Map<String, Long> noelDailyReset = new HashMap<>();
    private final Map<String, Integer> noelDailyUsed = new HashMap<>();
    private volatile boolean eventDirty;

    public boolean isOnlineOver30Min() {
        return System.currentTimeMillis() - sessionStartTime >= 30L * 60L * 1000L;
    }

    public synchronized void addNoelMobKill() {
        if (Util.isAfterMidnight(lastNoelMobKillDay)) {
            noelMobKillsToday = 0;
            lastNoelMobKillDay = System.currentTimeMillis();
        }
        noelMobKillsToday++;
        eventDirty = true;
    }

    public synchronized void recordWishDone() {
        noelWishCount++;
        eventDirty = true;
    }

    public synchronized void markWish6RubyReceived() {
        receivedNoelWish6Ruby = true;
        eventDirty = true;
    }

    public boolean canUseNoelDaily(String key, int maxCount) {
        return canUseDaily(key, maxCount);
    }

    public synchronized boolean canUseDaily(String key, int maxCount) {
        long last = noelDailyReset.getOrDefault(key, 0L);
        int used = noelDailyUsed.getOrDefault(key, 0);
        if (Util.isAfterMidnight(last)) {
            used = 0;
            noelDailyReset.put(key, System.currentTimeMillis());
        }
        if (used >= maxCount) {
            return false;
        }
        noelDailyUsed.put(key, used + 1);
        eventDirty = true;
        return true;
    }

    public synchronized void loadEventProgress(String eventCode) {
        if (player == null || eventCode == null || eventCode.isBlank()) {
            return;
        }
        LocalResultSet rs = null;
        try {
            rs = LocalManager.executeQuery(
                    "SELECT data_json FROM player_event_progress WHERE player_id = ? AND event_code = ?",
                    player.id, eventCode);
            if (!rs.next()) {
                return;
            }
            String json = rs.getString("data_json");
            if (json == null || json.isBlank()) {
                return;
            }
            Object parsed = JSONValue.parse(json);
            if (!(parsed instanceof JSONObject obj)) {
                return;
            }
            noelWishCount = toInt(obj.get("wishCount"));
            receivedNoelWish6Ruby = Boolean.TRUE.equals(obj.get("receivedWish6"));
            noelMobKillsToday = toInt(obj.get("mobKillsToday"));
            lastNoelMobKillDay = toLong(obj.get("mobKillDay"));

            noelDailyUsed.clear();
            if (obj.get("dailyUsed") instanceof JSONObject usedObj) {
                for (Object k : usedObj.keySet()) {
                    noelDailyUsed.put(String.valueOf(k), toInt(usedObj.get(k)));
                }
            }
            noelDailyReset.clear();
            if (obj.get("dailyReset") instanceof JSONObject resetObj) {
                for (Object k : resetObj.keySet()) {
                    noelDailyReset.put(String.valueOf(k), toLong(resetObj.get(k)));
                }
            }
            eventDirty = false;
        } catch (Exception e) {
            Logger.logException(ItemEvent.class, e);
        } finally {
            if (rs != null) {
                rs.dispose();
            }
        }
    }

    @SuppressWarnings("unchecked")
    public void saveEventProgress(String eventCode) {
        if (!eventDirty || player == null || eventCode == null || eventCode.isBlank()) {
            return;
        }
        String json;
        synchronized (this) {
            JSONObject obj = new JSONObject();
            obj.put("wishCount", noelWishCount);
            obj.put("receivedWish6", receivedNoelWish6Ruby);
            obj.put("mobKillsToday", noelMobKillsToday);
            obj.put("mobKillDay", lastNoelMobKillDay);

            JSONObject usedObj = new JSONObject();
            usedObj.putAll(noelDailyUsed);
            obj.put("dailyUsed", usedObj);

            JSONObject resetObj = new JSONObject();
            resetObj.putAll(noelDailyReset);
            obj.put("dailyReset", resetObj);

            json = obj.toJSONString();
            eventDirty = false;
        }
        try {
            LocalManager.executeUpdate(
                    "INSERT INTO player_event_progress (player_id, event_code, data_json) VALUES (?, ?, ?) "
                    + "ON DUPLICATE KEY UPDATE data_json = VALUES(data_json)",
                    player.id, eventCode, json);
        } catch (Exception e) {
            eventDirty = true;
            Logger.logException(ItemEvent.class, e);
        }
    }

    private static int toInt(Object val) {
        return val instanceof Number n ? n.intValue() : 0;
    }

    private static long toLong(Object val) {
        return val instanceof Number n ? n.longValue() : 0L;
    }

    public ItemEvent(Player player) {
        this.player = player;
    }

    public boolean canDropTatVoGiangSinh(int maxCount) {
        if (Util.isAfterMidnight(lastTVGSTime)) {
            remainingTVGSCount = maxCount;
            lastTVGSTime = System.currentTimeMillis();
            return true;
        } else if (remainingTVGSCount > 0) {
            remainingTVGSCount--;
            return true;
        }
        return false;
    }

    public boolean canDropRemainingChuongDongCount(int maxCount) {
        if (Util.isAfterMidnight(lastItemChuongDong)) {
            remainingChuongDongCount = maxCount;
            lastItemChuongDong = System.currentTimeMillis();
            return true;
        } else if (remainingChuongDongCount > 0) {
            remainingChuongDongCount--;
            return true;
        }
        return false;
    }

    public boolean canDropRemainingBanhQuyCount(int maxCount) {
        if (Util.isAfterMidnight(lastItemBanhQuy)) {
            remainingBanhQuyCount = maxCount;
            lastItemBanhQuy = System.currentTimeMillis();
            return true;
        } else if (remainingBanhQuyCount > 0) {
            remainingBanhQuyCount--;
            return true;
        }
        return false;
    }

    public boolean canDropRemainingCaTuyetCount(int maxCount) {
        if (Util.isAfterMidnight(lastItemCaTuyet)) {
            remainingCaTuyetCount = maxCount;
            lastItemCaTuyet = System.currentTimeMillis();
            return true;
        } else if (remainingCaTuyetCount > 0) {
            remainingCaTuyetCount--;
            return true;
        }
        return false;
    }

    public boolean canDropRemainingKeoDuongCount(int maxCount) {
        if (Util.isAfterMidnight(lastItemKeoDuong)) {
            remainingKeoDuongCount = maxCount;
            lastItemKeoDuong = System.currentTimeMillis();
            return true;
        } else if (remainingKeoDuongCount > 0) {
            remainingKeoDuongCount--;
            return true;
        }
        return false;
    }

    public boolean canDropRemainingKeoNguoiTuyetCount(int maxCount) {
        if (Util.isAfterMidnight(lastItemKeoNguoiTuyet)) {
            remainingKeoNguoiTuyetCount = maxCount;
            lastItemKeoNguoiTuyet = System.currentTimeMillis();
            return true;
        } else if (remainingKeoNguoiTuyetCount > 0) {
            remainingKeoNguoiTuyetCount--;
            return true;
        }
        return false;
    }

    public boolean canDropHoaHong(int maxCount) {
        if (Util.isAfterMidnight(lastHHTime)) {
            remainingHHCount = maxCount;
            lastHHTime = System.currentTimeMillis();
            return true;
        } else if (remainingHHCount > 0) {
            remainingHHCount--;
            return true;
        }
        return false;
    }

    public boolean canDropBinhNuoc(int maxCount) {
        if (Util.isAfterMidnight(lastBNTime)) {
            remainingBNCount = maxCount;
            lastBNTime = System.currentTimeMillis();
            return true;
        } else if (remainingBNCount > 0) {
            remainingBNCount--;
            return true;
        }
        return false;
    }

   public boolean canDropManhVo(int maxCount) {
    if (Util.isAfterMidnight(lastItemManhVo)) {
        remainingManhVo = maxCount;
        lastItemManhVo = System.currentTimeMillis();
        return true;
    } else if (remainingManhVo > 0) {
        remainingManhVo--;
        return true;
    }
    return false;
}
}
