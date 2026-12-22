package nro.models.event;

import nro.models.data.LocalManager;
import nro.models.data.LocalResultSet;
import nro.models.event_list.Christmas;
import nro.models.event_list.Default;
import nro.models.event_list.Halloween;
import nro.models.event_list.HungVuong;
import nro.models.event_list.InternationalWomensDay;
import nro.models.event_list.LunarNewYear;
import nro.models.event_list.Summer;
import nro.models.event_list.TopRace;
import nro.models.event_list.TopUp;
import nro.models.event_list.TrungThu;
import nro.models.services.TopRaceService;
import nro.models.utils.Logger;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

public class EventManager {

    private static EventManager instance;

    public static boolean LUNNAR_NEW_YEAR = false;

    public static boolean INTERNATIONAL_WOMANS_DAY = false;

    public static boolean CHRISTMAS = false;

    public static boolean HALLOWEEN = false;

    public static boolean HUNG_VUONG = false;

    public static boolean TRUNG_THU = false;

    public static boolean SUMMER = false;

    public static boolean TOP_RACE = false;

    public static boolean TOP_UP = true;

    private static final Map<String, Boolean> EVENT_STATUS = new HashMap<>();
    private static final Map<String, Boolean> EVENT_TIMED = new HashMap<>();
    private static final Map<String, LocalDateTime> EVENT_END_TIME = new HashMap<>();

    public static EventManager gI() {
        if (instance == null) {
            instance = new EventManager();
        }
        return instance;
    }

    public static boolean isEventActive(String code) {
        if (code == null) {
            return false;
        }
        return EVENT_STATUS.getOrDefault(code.toUpperCase(), false);
    }

    public static String getActiveTimedEventsInfo() {
        StringBuilder sb = new StringBuilder();
        LocalDateTime now = LocalDateTime.now();
        for (Map.Entry<String, Boolean> entry : EVENT_STATUS.entrySet()) {
            String code = entry.getKey();
            if (!Boolean.TRUE.equals(entry.getValue()) || !Boolean.TRUE.equals(EVENT_TIMED.get(code))) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append(", ");
            }
            sb.append(code);
            LocalDateTime end = EVENT_END_TIME.get(code);
            if (end != null) {
                java.time.Duration d = java.time.Duration.between(now, end);
                if (d.isNegative() || d.isZero()) {
                    sb.append(" (vừa hết hạn)");
                } else {
                    long days = d.toDays();
                    long hours = d.toHoursPart();
                    long mins = d.toMinutesPart();
                    if (days > 0) {
                        sb.append(" (còn ").append(days).append("n ").append(hours).append("g)");
                    } else if (hours > 0) {
                        sb.append(" (còn ").append(hours).append("g ").append(mins).append("p)");
                    } else {
                        sb.append(" (còn ").append(mins).append("p)");
                    }
                }
            } else {
                sb.append(" (không giới hạn)");
            }
        }
        return sb.length() > 0 ? sb.toString() : "Không có";
    }

    private boolean loadFromDatabase() {
        LocalResultSet rs = null;
        try {
            rs = LocalManager.executeQuery(
                    "SELECT code, start_date, end_date FROM events");
            LocalDateTime now = LocalDateTime.now();
            EVENT_STATUS.clear();
            EVENT_TIMED.clear();
            EVENT_END_TIME.clear();
            while (rs.next()) {
                String code = rs.getString("code");
                if (code == null || code.isBlank()) {
                    continue;
                }
                code = code.trim().toUpperCase();
                if ("TOP_RACE".equals(code)) {
                    continue;
                }
                Timestamp startTs = rs.getTimestamp("start_date");
                Timestamp endTs = rs.getTimestamp("end_date");
                boolean timed = startTs != null || endTs != null;
                boolean active = (startTs == null || !now.isBefore(startTs.toLocalDateTime()))
                        && (endTs == null || !now.isAfter(endTs.toLocalDateTime()));
                EVENT_STATUS.put(code, active);
                EVENT_TIMED.put(code, timed);
                if (endTs != null) {
                    EVENT_END_TIME.put(code, endTs.toLocalDateTime());
                }
            }
            TopRaceService.Schedule topRaceSchedule = TopRaceService.gI().getSchedule();
            if (topRaceSchedule != null && topRaceSchedule.valid()) {
                EVENT_STATUS.put("TOP_RACE", topRaceSchedule.active());
                EVENT_TIMED.put("TOP_RACE", true);
                EVENT_END_TIME.put("TOP_RACE", topRaceSchedule.endAt().toLocalDateTime());
            }
            LUNNAR_NEW_YEAR = EVENT_STATUS.getOrDefault("LUNAR_NEW_YEAR", false);
            INTERNATIONAL_WOMANS_DAY = EVENT_STATUS.getOrDefault("INTERNATIONAL_WOMANS_DAY", false);
            HALLOWEEN = EVENT_STATUS.getOrDefault("HALLOWEEN", false);
            CHRISTMAS = EVENT_STATUS.getOrDefault("CHRISTMAS", false);
            HUNG_VUONG = EVENT_STATUS.getOrDefault("HUNG_VUONG", false);
            TRUNG_THU = EVENT_STATUS.getOrDefault("TRUNG_THU", false);
            SUMMER = EVENT_STATUS.getOrDefault("SUMMER", false);
            TOP_RACE = EVENT_STATUS.getOrDefault("TOP_RACE", false);
            TOP_UP = EVENT_STATUS.getOrDefault("TOP_UP", false);
            // Khi đang đua top thì không chạy bất kỳ sự kiện mùa nào khác
            if (TOP_RACE) {
                LUNNAR_NEW_YEAR = false;
                INTERNATIONAL_WOMANS_DAY = false;
                HALLOWEEN = false;
                CHRISTMAS = false;
                HUNG_VUONG = false;
                TRUNG_THU = false;
                SUMMER = false;
                EVENT_STATUS.put("LUNAR_NEW_YEAR", false);
                EVENT_STATUS.put("INTERNATIONAL_WOMANS_DAY", false);
                EVENT_STATUS.put("HALLOWEEN", false);
                EVENT_STATUS.put("CHRISTMAS", false);
                EVENT_STATUS.put("HUNG_VUONG", false);
                EVENT_STATUS.put("TRUNG_THU", false);
                EVENT_STATUS.put("SUMMER", false);
            }
            return true;
        } catch (Exception e) {
            Logger.logException(EventManager.class, e);
            return false;
        } finally {
            if (rs != null) {
                rs.dispose();
            }
        }
    }
 
     public synchronized void refreshStatus() {
         loadFromDatabase();
     }

     public static boolean isTopRaceEnded() {
         LocalDateTime end = EVENT_END_TIME.get("TOP_RACE");
         return Boolean.TRUE.equals(EVENT_TIMED.get("TOP_RACE"))
                 && end != null
                 && !LocalDateTime.now().isBefore(end);
     }

    public void init() {
        boolean loaded = loadFromDatabase();
        boolean runDefault = !loaded || EVENT_STATUS.getOrDefault("DEFAULT", true);

        if (runDefault) {
            new Default().init();
            if (Boolean.TRUE.equals(EVENT_TIMED.get("DEFAULT"))) {
                Logger.success("[EventManager] Đã bật event: DEFAULT\n");
            }
        }
        if (LUNNAR_NEW_YEAR) {
            new LunarNewYear().init();
            if (Boolean.TRUE.equals(EVENT_TIMED.get("LUNAR_NEW_YEAR"))) {
                Logger.success("[EventManager] Đã bật event: LUNAR_NEW_YEAR\n");
            }
        }
        if (INTERNATIONAL_WOMANS_DAY) {
            new InternationalWomensDay().init();
            if (Boolean.TRUE.equals(EVENT_TIMED.get("INTERNATIONAL_WOMANS_DAY"))) {
                Logger.success("[EventManager] Đã bật event: INTERNATIONAL_WOMANS_DAY\n");
            }
        }
        if (HALLOWEEN) {
            new Halloween().init();
            if (Boolean.TRUE.equals(EVENT_TIMED.get("HALLOWEEN"))) {
                Logger.success("[EventManager] Đã bật event: HALLOWEEN\n");
            }
        }
        if (CHRISTMAS) {
            new Christmas().init();
            if (Boolean.TRUE.equals(EVENT_TIMED.get("CHRISTMAS"))) {
                Logger.success("[EventManager] Đã bật event: CHRISTMAS\n");
            }
        }
        if (HUNG_VUONG) {
            new HungVuong().init();
            if (Boolean.TRUE.equals(EVENT_TIMED.get("HUNG_VUONG"))) {
                Logger.success("[EventManager] Đã bật event: HUNG_VUONG\n");
            }
        }
        if (TRUNG_THU) {
            new TrungThu().init();
            if (Boolean.TRUE.equals(EVENT_TIMED.get("TRUNG_THU"))) {
                Logger.success("[EventManager] Đã bật event: TRUNG_THU\n");
            }
        }
        if (SUMMER) {
            new Summer().init();
            if (Boolean.TRUE.equals(EVENT_TIMED.get("SUMMER"))) {
                Logger.success("[EventManager] Đã bật event: SUMMER\n");
            }
        }
        if (TOP_RACE) {
            new TopRace().init();
            if (Boolean.TRUE.equals(EVENT_TIMED.get("TOP_RACE"))) {
                Logger.success("[EventManager] Đã bật event: TOP_RACE (đã tắt mọi sự kiện mùa khác)\n");
            }
        }
        if (TOP_UP) {
            new TopUp().init();
            if (Boolean.TRUE.equals(EVENT_TIMED.get("TOP_UP"))) {
                Logger.success("[EventManager] Đã bật event: TOP_UP\n");
            }
        }
    }
}
