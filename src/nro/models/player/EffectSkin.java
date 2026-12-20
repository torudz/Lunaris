package nro.models.player;

import nro.models.item.Item;
import nro.models.item.Item.ItemOption;
import nro.models.mob.Mob;
import nro.models.services.ItemService;
import nro.models.services.PlayerService;
import nro.models.services.Service;
import nro.models.services.InventoryService;
import nro.models.map.service.MapService;
import nro.models.utils.Util;
import java.util.ArrayList;
import java.util.List;
import lombok.Setter;
import nro.models.services.EffectSkillService;
import nro.models.skill.Skill;

/**
 *
 * @author By Mr Blue
 *
 */
public class EffectSkin {

    public static final String[] textOdo = new String[]{
        "Hôi quá, tránh xa ta ra", "Biến đi", "Trời ơi đồ ở dơ",
        "Thúi quá", "Mùi gì hôi quá"
    };

    public static final String[] textXinbato = new String[]{
        "Im đi, ông xinbato", "Thôi ông câm mẹ mồm đi", "Phân tâm quá",
        "Phân tâm quá", " Phân tâm quá"
    };

    private static final String[] textThoBulma = new String[]{
        "Wow, sexy quá"
    };

    private static final String[] textBuffSD = new String[]{
        "Wow! Sexy quá",};

    @Setter
    private Player player;
    private int tlNeDon;

    public EffectSkin(Player player) {
        this.player = player;
        this.xHPKI = 1;
        this.xDame = 1;
    }

    public long lastTimeAttack;
    public long lastTimeVoHinh;
    private long lastTimeOdo;
    private long lastTimeXinbato;
    private long lastTimeHpHoi10s;
    private long lastTimeHoiClan30s;
    private long lastTimeAuraChat;
    private long lastTimeltdb;
    private long lastTimeThoBulma;
    private long lastTimeMaPhongBa;
    private long lastTimeXenHutHpKi;

    public long lastTimeAddTimeTrainArmor;
    public long lastTimeSubTimeTrainArmor;

    public boolean isVoHinh;

    public long lastTimeXHPKI;
    public int xHPKI;

    public long lastTimeXDame;
    public int xDame;

    public long lastTimeUpdateCTHT;

    private long lastTimeTanHinh;
    private long lastTimeLamCham;
    private long lastTimeHoaDa;
    private long lastTimeHalloween;
    public long lastTimeXChuong;
    public boolean isXChuong;
    public boolean isXDame;
    private long lastTimeTokuda;

    public void update() {
        updateVoHinh();
        if (!this.player.isDie() && this.player.zone != null && !MapService.gI().isMapOffline(this.player.zone.map.mapId)) {
            updateOdo();
            updateHpHoi10s();
            updateHoiClan30s();
            updateAuraChat();
            updateXinbato();
            updateThoBulma();
            updateMaPhongBa();
            updateXenHutXungQuanh();
            updateTanHinh();
            updateHoaDa();
            updateLamCham();
            updateXChuong();
//            updateHalloween();
        }
        if (!this.player.isBoss && !this.player.isPet && !player.isNewPet) {
            updateTrainArmor();
        }
        if (xHPKI != 1 && Util.canDoWithTime(lastTimeXHPKI, 1800000)) {
            xHPKI = 1;
            Service.gI().point(player);
        }
        if (xDame != 1 && Util.canDoWithTime(lastTimeXDame, 1800000)) {
            xDame = 1;
            Service.gI().point(player);
        }
        updateCTHaiTac();
    }

    private void updateCTHaiTac() {
        if (this.player.setClothes != null && this.player.setClothes.ctHaiTac != -1
                && this.player.zone != null
                && Util.canDoWithTime(lastTimeUpdateCTHT, 5000)) {
            int count = 0;
            int[] cts = new int[9];
            cts[this.player.setClothes.ctHaiTac - 618] = this.player.setClothes.ctHaiTac;
            List<Player> players = new ArrayList<>();
            players.add(player);
            try {
                for (Player pl : player.zone.getNotBosses()) {
                    if (!player.equals(pl) && pl.setClothes.ctHaiTac != -1 && Util.getDistance(player, pl) <= 300) {
                        cts[pl.setClothes.ctHaiTac - 618] = pl.setClothes.ctHaiTac;
                        players.add(pl);
                    }
                }
            } catch (Exception e) {
                e.printStackTrace();
            }
            for (int i = 0; i < cts.length; i++) {
                if (cts[i] != 0) {
                    count++;
                }
            }
            for (Player pl : players) {
                Item ct = pl.inventory.itemsBody.get(5);
                if (ct.isNotNullItem() && ct.template.id >= 618 && ct.template.id <= 626) {
                    for (Item.ItemOption io : ct.itemOptions) {
                        if (io.optionTemplate.id == 147
                                || io.optionTemplate.id == 77
                                || io.optionTemplate.id == 103) {
                            io.param = count * 3;
                        }
                    }
                }
                if (!pl.isPet && !pl.isNewPet && Util.canDoWithTime(lastTimeUpdateCTHT, 5000)) {
                    InventoryService.gI().sendItemBody(pl);
                }
                pl.effectSkin.lastTimeUpdateCTHT = System.currentTimeMillis();
            }
        }
    }

    private void updateXenHutXungQuanh() {
        try {
            if (this.player.nPoint != null && (player.nPoint.hp < player.nPoint.hpMax || player.nPoint.mp < player.nPoint.mpMax)) {
                int param = this.player.nPoint.tlHutHpMpXQ;
                if (param > 0) {
                    if (!this.player.isDie() && Util.canDoWithTime(lastTimeXenHutHpKi, 5000)) {
                        int hpHut = 0;
                        int mpHut = 0;
                        List<Player> players = new ArrayList<>();
                        List<Player> playersMap = this.player.zone.getNotBosses();
                        for (Player pl : playersMap) {
                            if (!this.player.equals(pl) && !pl.isBoss && !pl.isDie()
                                    && Util.getDistance(this.player, pl) <= 200) {
                                players.add(pl);
                            }

                        }
                        for (Mob mob : this.player.zone.mobs) {
                            if (mob.point.gethp() > 1) {
                                if (Util.getDistance(this.player, mob) <= 200) {
                                    long subHp = mob.point.getHpFull() * param / 100L;
                                    if (subHp >= mob.point.gethp()) {
                                        subHp = mob.point.gethp() - 1;
                                    }
                                    hpHut += subHp;
                                    mob.injured(null, subHp, false);
                                }
                            }
                        }
                        for (Player pl : players) {
                            long subHp = pl.nPoint.hpMax * param / 100L;
                            long subMp = pl.nPoint.mpMax * param / 100L;
                            if (subHp >= pl.nPoint.hp) {
                                subHp = pl.nPoint.hp - 1;
                            }
                            if (subMp >= pl.nPoint.mp) {
                                subMp = pl.nPoint.mp - 1;
                            }
                            hpHut += subHp;
                            mpHut += subMp;
                            PlayerService.gI().sendInfoHpMpMoney(pl);
                            Service.gI().Send_Info_NV(pl);
                            pl.injured(null, subHp, true, false);
                        }
                        this.player.nPoint.addHp(hpHut);
                        this.player.nPoint.addMp(mpHut);
                        PlayerService.gI().sendInfoHpMpMoney(this.player);
                        Service.gI().Send_Info_NV(this.player);
                        this.lastTimeXenHutHpKi = System.currentTimeMillis();
                    }
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void updateOdo() {
        try {
            if (this.player.nPoint != null) {
                int param = this.player.nPoint.tlHpGiamODo;
                if (param > 0) {
                    if (Util.canDoWithTime(lastTimeOdo, 10000)) {
                        List<Player> playersMap = this.player.zone.getNotBosses();
                        for (int i = playersMap.size() - 1; i >= 0; i--) {
                            Player pl = playersMap.get(i);
                            if (pl != null && pl.nPoint != null && !this.player.equals(pl) && !pl.isBoss && !pl.isDie()
                                    && Util.getDistance(this.player, pl) <= 200) {
                                long subHp = pl.nPoint.hpMax * param / 100L;
                                if (subHp >= pl.nPoint.hp) {
                                    subHp = pl.nPoint.hp - 1;
                                }
                                Service.gI().chat(pl, textOdo[Util.nextInt(0, textOdo.length - 1)]);
                                PlayerService.gI().sendInfoHpMpMoney(pl);
                                Service.gI().Send_Info_NV(pl);
                                pl.injured(null, subHp, true, false);
                            }

                        }
                        this.lastTimeOdo = System.currentTimeMillis();
                    }
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private static final String[] TEXT_DEP_117 = {
        "Đẹp quá không đỡ nổi!", "Ôi trời ơi, tỏa sáng quá!", "Nhìn mà mê luôn á!", "Khí chất ngút trời!"
    };
    private static final String[] TEXT_CUTE_226 = {
        "Cute xỉu luôn rồi!", "Đáng yêu quá chịu không nổi!", "Dễ thương thế này đánh sao nỡ!", "Tim đập thình thịch luôn!"
    };
    private static final String[] TEXT_COOL_250 = {
        "Cool ngầu quá anh ơi!", "Khí chất lạnh lùng thực sự!", "Đứng cạnh thôi đã thấy mạnh!", "Quá chất, quá chiến!"
    };
    private static final String[] TEXT_HAC_HOA_249 = {
        "Ám khí bùng nổ rồi!", "Cảm nhận được sức mạnh hắc ám!", "Năng lượng tràn đầy luôn!", "Hắc hóa rồi, tới công chuyện!"
    };
    private static final String[] TEXT_NGAU_259 = {
        "Ngầu thế ai chơi lại!", "Nhìn thôi đã thấy vững như núi!", "Giáp tinh thần tăng vọt!", "Đứng cạnh thấy an tâm hẳn!"
    };
    private static final String[] TEXT_WOW_262 = {
        "Wow! Hôm nay tay thơm quá!", "Cảm giác sắp nổ chí mạng!", "Mắt sáng rực lên rồi!", "Trời ơi đỉnh quá vậy!"
    };
    private static final String[] TEXT_HOI_HP_251 = {
        "Ấm áp hẳn người!", "Lại khỏe như trâu rồi!", "Hồi sức kịp lúc quá!"
    };
    private static final String[] TEXT_HOI_KI_178 = {
        "KI lại tràn trề rồi!", "Năng lượng dâng trào!", "Sẵn sàng tung chiêu tiếp!"
    };
    private static final String[] TEXT_CLAN_221 = {
        "Có anh em bang đứng cạnh thật đã!", "Tinh thần đồng đội muôn năm!", "Cùng nhau chiến tới bến!"
    };

    private static String randText(String[] arr) {
        return arr[Util.nextInt(arr.length)];
    }

    private void updateHpHoi10s() {
        if (this.player.nPoint == null) {
            return;
        }
        int hpPct = this.player.nPoint.tlHpHoi10s;
        int kiPct = this.player.nPoint.tlKiHoi10s;
        if (hpPct <= 0 && kiPct <= 0) {
            return;
        }
        if (!Util.canDoWithTime(lastTimeHpHoi10s, 10_000)) {
            return;
        }
        this.lastTimeHpHoi10s = System.currentTimeMillis();
        if (kiPct > 0) {
            long mpHeal = this.player.nPoint.mpMax * kiPct / 100L;
            if (mpHeal > 0) {
                PlayerService.gI().hoiPhuc(this.player, 0, mpHeal); // option 178
                Service.gI().chat(this.player, randText(TEXT_HOI_KI_178));
            }
        }
        if (hpPct > 0) {
            for (Player pl : this.player.zone.getPlayers()) {
                if (pl != null && pl.nPoint != null && !pl.isDie()
                        && Util.getDistance(this.player, pl) <= 200) {
                    long heal = pl.nPoint.hpMax * hpPct / 100L;
                    if (heal > 0) {
                        PlayerService.gI().hoiPhuc(pl, heal, 0); // option 251
                        Service.gI().chat(pl, randText(TEXT_HOI_HP_251));
                    }
                }
            }
        }
    }

    private void updateHoiClan30s() {
        if (this.player.nPoint == null || this.player.nPoint.tlHoiHpKiClan30s <= 0) {
            return;
        }
        if (!Util.canDoWithTime(lastTimeHoiClan30s, 30_000)) {
            return;
        }
        this.lastTimeHoiClan30s = System.currentTimeMillis();
        int pct = this.player.nPoint.tlHoiHpKiClan30s;
        for (Player pl : this.player.zone.getPlayers()) {
            boolean sameClan = pl.equals(this.player)
                    || (this.player.clan != null && pl.clan != null && this.player.clan.id == pl.clan.id);
            if (pl != null && pl.nPoint != null && !pl.isDie() && sameClan) {
                long hpHeal = pl.nPoint.hpMax * pct / 100L;
                long mpHeal = pl.nPoint.mpMax * pct / 100L;
                if (hpHeal > 0 || mpHeal > 0) {
                    PlayerService.gI().hoiPhuc(pl, hpHeal, mpHeal); // option 221
                    Service.gI().chat(pl, randText(TEXT_CLAN_221));
                }
            }
        }
    }

    private void updateAuraChat() {
        if (!Util.canDoWithTime(lastTimeAuraChat, 15_000) || this.player.inventory == null) {
            return;
        }
        String[] pool = null;
        for (Item it : this.player.inventory.itemsBody) {
            if (it == null || !it.isNotNullItem() || it.itemOptions == null) {
                continue;
            }
            for (ItemOption io : it.itemOptions) {
                pool = switch (io.optionTemplate.id) {
                    case 117 -> TEXT_DEP_117;
                    case 226 -> TEXT_CUTE_226;
                    case 250 -> TEXT_COOL_250;
                    case 249 -> TEXT_HAC_HOA_249;
                    case 259 -> TEXT_NGAU_259;
                    case 262 -> TEXT_WOW_262;
                    default -> null;
                };
                if (pool != null) {
                    break;
                }
            }
            if (pool != null) {
                break;
            }
        }
        if (pool == null) {
            return;
        }
        this.lastTimeAuraChat = System.currentTimeMillis();
        for (Player pl : this.player.zone.getPlayers()) {
            if (pl != null && !pl.isDie() && (pl.equals(this.player) || Util.getDistance(this.player, pl) <= 200)) {
                Service.gI().chat(pl, randText(pool));
            }
        }
    }

    private void updateXinbato() {
        try {
            if (this.player.nPoint == null) {
                return;
            }

            boolean hasXinbato = false;
            for (Item item : player.inventory.itemsBody) {
                if (item != null && item.itemOptions != null) {
                    for (ItemOption io : item.itemOptions) {
                        if (io.optionTemplate.id == 111) {
                            hasXinbato = true;
                            break;
                        }
                    }
                }
                if (hasXinbato) {
                    break;
                }
            }

            if (!hasXinbato) {
                return;
            }

            if (!Util.canDoWithTime(lastTimeXinbato, 10_000)) {
                return;
            }

            int addNeDon = 50;

            List<Player> playersMap = this.player.zone.getPlayers();
            for (Player pl : playersMap) {
                if (pl != null && pl.nPoint != null && !pl.isDie()
                        && Util.getDistance(this.player, pl) <= 200) {

                    int baseNeDon = pl.nPoint.tlNeDon;

                    int buffNeDon = Math.min(addNeDon, 90 - baseNeDon);
                    if (buffNeDon > 0) {
                        pl.nPoint.tlNeDonBuffXinbato = buffNeDon;
                        pl.nPoint.timeXinbatoBuff = System.currentTimeMillis();
                        Service.gI().chat(pl, textXinbato[Util.nextInt(0, textXinbato.length - 1)]);
                        PlayerService.gI().sendInfoHpMpMoney(pl);
                        Service.gI().Send_Info_NV(pl);
                    }
                }
            }

            if (!this.player.isDie()) {
                int baseNeDon = this.player.nPoint.tlNeDon;
                int buffNeDon = Math.min(addNeDon, 90 - baseNeDon);
                if (buffNeDon > 0) {
                    this.player.nPoint.tlNeDonBuffXinbato = buffNeDon;
                    this.player.nPoint.timeXinbatoBuff = System.currentTimeMillis();
                    Service.gI().chat(this.player, textXinbato[Util.nextInt(0, textXinbato.length - 1)]);
                    PlayerService.gI().sendInfoHpMpMoney(this.player);
                    Service.gI().Send_Info_NV(this.player);
                }
            }

            this.lastTimeXinbato = System.currentTimeMillis();

        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void updateThoBulma() {
        try {
            if (this.player.nPoint != null && this.player.nPoint.tlSexyDame > 0) {
                if (Util.canDoWithTime(lastTimeThoBulma, 10000)) {

                    List<Player> playersMap = this.player.zone.getNotBosses();
                    for (int i = playersMap.size() - 1; i >= 0; i--) {
                        Player pl = playersMap.get(i);
                        if (pl != null && pl.nPoint != null && !this.player.equals(pl) && !pl.isBoss && !pl.isDie()
                                && Util.getDistance(this.player, pl) <= 120) {
                            if (player.nPoint.isThoBulma) {
                                Service.gI().chat(pl, textThoBulma[Util.nextInt(0, textThoBulma.length - 1)]);
                            } else {
                                Service.gI().chat(pl, textBuffSD[Util.nextInt(0, textBuffSD.length - 1)]);
                            }
                            EffectSkillService.gI().setDameBuff(player, 11000, player.nPoint.tlSexyDame);
                        }
                    }
                    this.lastTimeThoBulma = System.currentTimeMillis();
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void updateTanHinh() {
        try {
            if (this.player.nPoint != null && this.player.nPoint.isTanHinh) {
                if (Util.canDoWithTime(lastTimeTanHinh, 5000)) {
                    EffectSkillService.gI().setIsTanHinh(player, 1500);
                    this.lastTimeTanHinh = System.currentTimeMillis();
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void updateHoaDa() {
        try {
            if (this.player.nPoint != null && this.player.nPoint.isHoaDa) {
                if (Util.canDoWithTime(lastTimeHoaDa, 30000)) {
                    List<Player> playersMap = this.player.zone.getNotBosses();
                    for (int i = playersMap.size() - 1; i >= 0; i--) {
                        Player pl = playersMap.get(i);
                        if (pl != null && pl.nPoint != null && !this.player.equals(pl) && !pl.isBoss && !pl.isDie()
                                && Util.getDistance(this.player, pl) <= 200) {
                            EffectSkillService.gI().setIsStone(pl, 6000);
                        }

                    }
                    this.lastTimeHoaDa = System.currentTimeMillis();
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void updateLamCham() {
        try {
            if (this.player.nPoint != null && this.player.nPoint.isLamCham) {
                if (Util.canDoWithTime(lastTimeLamCham, 10000)) {

                    List<Player> playersMap = this.player.zone.getNotBosses();
                    for (int i = playersMap.size() - 1; i >= 0; i--) {
                        Player pl = playersMap.get(i);
                        if (pl != null && pl.nPoint != null && !this.player.equals(pl) && !pl.isBoss && !pl.isDie()
                                && Util.getDistance(this.player, pl) <= 200) {
                            Service.gI().chat(pl, "Nặng quá!");
                            EffectSkillService.gI().setIsLamCham(pl, 5000);
                        }

                    }
                    this.lastTimeLamCham = System.currentTimeMillis();
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void updateXChuong() {
        try {
            if (this.player.nPoint != null && this.player.nPoint.xChuong != 0) {
                if (Util.canDoWithTime(lastTimeXChuong, 60000)) {
                    this.isXChuong = true;
                    this.lastTimeXChuong = System.currentTimeMillis();
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void updateMaPhongBa() {
        try {
            if (this.player.effectSkill != null && this.player.effectSkill.isBinh && this.player.effectSkill.playerUseMafuba != null) {
                if (Util.canDoWithTime(lastTimeMaPhongBa, 500) && this.player.effectSkill.playerUseMafuba.playerSkill != null) {
                    double param = this.player.effectSkill.playerUseMafuba.playerSkill.getSkillbyId(Skill.MA_PHONG_BA).point * (this.player.effectSkill.typeBinh == 0 ? 1 : 2);
                    long subHp = (long) (this.player.effectSkill.playerUseMafuba.nPoint.hpMax * param / 100.0);
                    if (subHp >= this.player.nPoint.hp) {
                        subHp = Math.abs(this.player.nPoint.hp - 100);
                    }
                    PlayerService.gI().sendInfoHpMpMoney(this.player);
                    Service.gI().Send_Info_NV(this.player);
                    this.player.injured(this.player.effectSkill.playerUseMafuba, subHp, true, false);
                    this.lastTimeMaPhongBa = System.currentTimeMillis();
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    // private void updateHalloween() {
    //     try {
    //         if (this.player.effectSkill != null && this.player.effectSkill.isHalloween) {
    //             if (Util.canDoWithTime(lastTimeHalloween, 10000)) {
    //                 List<Player> playersMap = this.player.zone.getNotBosses();
    //                 for (int i = playersMap.size() - 1; i >= 0; i--) {
    //                     Player pl = playersMap.get(i);
    //                     if (pl != null && pl.nPoint != null && !this.player.equals(pl) && pl.effectSkill != null && !pl.effectSkill.isHalloween && !pl.isPet && !pl.isDie()
    //                             && Util.getDistance(this.player, pl) <= 200) {
    //                         EffectSkillService.gI().setIsHalloween(pl, -1, 1800000);
    //                     }
    //                 }
    //                 this.lastTimeHalloween = System.currentTimeMillis();
    //             }
    //         }
    //     } catch (Exception e) {
    //         e.printStackTrace();
    //     }
    // }
    //giáp tập luyện
    private void updateTrainArmor() {
        if (Util.canDoWithTime(lastTimeAddTimeTrainArmor, 60000) && !Util.canDoWithTime(lastTimeAttack, 30000)) {
            if (this.player.nPoint.wearingTrainArmor) {
                for (Item.ItemOption io : this.player.inventory.trainArmor.itemOptions) {
                    if (io.optionTemplate.id == 9) {
                        if (io.param < 1000) {
                            io.param++;
                            InventoryService.gI().sendItemBody(player);
                        }
                        break;
                    }
                }
            }
            this.lastTimeAddTimeTrainArmor = System.currentTimeMillis();
        }
        if (Util.canDoWithTime(lastTimeSubTimeTrainArmor, 60000)) {
            for (Item item : this.player.inventory.itemsBag) {
                if (item.isNotNullItem()) {
                    if (ItemService.gI().isTrainArmor(item)) {
                        for (Item.ItemOption io : item.itemOptions) {
                            if (io.optionTemplate.id == 9) {
                                if (io.param > 0) {
                                    io.param--;
                                }
                            }
                        }
                    }
                } else {
                    break;
                }
            }
            for (Item item : this.player.inventory.itemsBox) {
                if (item.isNotNullItem()) {
                    if (ItemService.gI().isTrainArmor(item)) {
                        for (Item.ItemOption io : item.itemOptions) {
                            if (io.optionTemplate.id == 9) {
                                if (io.param > 0) {
                                    io.param--;
                                }
                            }
                        }
                    }
                } else {
                    break;
                }
            }
            this.lastTimeSubTimeTrainArmor = System.currentTimeMillis();
            InventoryService.gI().sendItemBags(player);
            Service.gI().point(this.player);
        }
    }

    private void updateVoHinh() {
        if (this.player.nPoint != null && this.player.nPoint.wearingVoHinh) {
            if (Util.canDoWithTime(lastTimeAttack, 5000)) {
                isVoHinh = Util.canDoWithTime(lastTimeVoHinh, 5000);
            } else {
                isVoHinh = false;
            }
        } else {
            isVoHinh = false;
        }
    }

    public void dispose() {
        this.player = null;
    }
}
