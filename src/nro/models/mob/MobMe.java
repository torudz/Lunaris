package nro.models.mob;
import nro.models.map.Zone;
import nro.models.player.Player;
import nro.models.utils.SkillUtil;
import nro.models.services.Service;
import nro.models.utils.Util;
import nro.models.network.Message;

public final class MobMe extends Mob {

    private Player player;
    private final long lastTimeSpawn;
    private final int timeSurvive;

    public MobMe(Player player) {
        super();
        this.player = player;
        this.id = (int) player.id;
        int level = player.playerSkill.getSkillbyId(12).point;
        this.tempId = SkillUtil.getTempMobMe(level);
        this.point.maxHp = SkillUtil.getHPMobMe(player.nPoint.hpMax, level);
        this.point.dame = SkillUtil.getHPMobMe(player.nPoint.getDameAttack(false), level);
        this.point.hp = this.point.maxHp;
        this.zone = player.zone;
        this.lastTimeSpawn = System.currentTimeMillis();
        this.timeSurvive = SkillUtil.getTimeSurviveMobMe(level);
        spawn();
    }

    @Override
    public void update() {
        if (Util.canDoWithTime(lastTimeSpawn, timeSurvive) && this.player.setClothes.pikkoroDaimao != 5) {
            this.mobMeDie();
            this.dispose();
        }
    }

    public void attack(Player pl, Mob mob, boolean miss) {
        Message msg;
        try {
            if (pl != null) {
                long dame = !miss ? this.point.dame : 0;
                if ((pl.nPoint.hp > dame && pl.nPoint.hp > pl.nPoint.hpMax * 0.05) || this.player.setClothes.pikkoroDaimao == 5) {
                    long dameHit = pl.injured(this.player, dame, true, true);
                    if (this.player.zone != null) {
                        for (Player plReceive : this.player.zone.getPlayers()) {
                            if (plReceive != null && plReceive.getSession() != null) {
                                msg = new Message(-95);
                                msg.writer().writeByte(2);
                                msg.writer().writeInt(this.id);
                                msg.writer().writeInt((int) pl.id);
                                Service.gI().writeStat(msg, plReceive, dameHit);
                                Service.gI().writeStat(msg, plReceive, pl.nPoint.hp);
                                plReceive.sendMessage(msg);
                                msg.cleanup();
                            }
                        }
                    }
                }
            }

            if (mob != null) {
                if (mob.point.gethp() > this.point.dame) {
                    long tnsm = mob.getTiemNangForPlayer(this.player, this.point.dame);
                    mob.point.sethp(mob.point.gethp() - this.point.dame);
                    if (this.player.zone != null) {
                        for (Player plReceive : this.player.zone.getPlayers()) {
                            if (plReceive != null && plReceive.getSession() != null) {
                                msg = new Message(-95);
                                msg.writer().writeByte(3);
                                msg.writer().writeInt(this.id);
                                msg.writer().writeInt((int) mob.id);
                                Service.gI().writeStat(msg, plReceive, mob.point.gethp());
                                Service.gI().writeStat(msg, plReceive, this.point.dame);
                                plReceive.sendMessage(msg);
                                msg.cleanup();
                            }
                        }
                    }
                    Service.gI().addSMTN(player, (byte) 2, tnsm, true);
                }
            }
        } catch (Exception e) {
        }
    }

    //tạo mobme
    public void spawn() {
        if (this.player == null || this.player.zone == null) {
            return;
        }
        try {
            for (Player plReceive : this.player.zone.getPlayers()) {
                if (plReceive != null && plReceive.getSession() != null) {
                    Message msg = new Message(-95);
                    msg.writer().writeByte(0);//type
                    msg.writer().writeInt((int) player.id);
                    msg.writer().writeShort(this.tempId);
                    Service.gI().writeStat(msg, plReceive, this.point.hp);// hp mob
                    plReceive.sendMessage(msg);
                    msg.cleanup();
                }
            }
        } catch (Exception e) {
        }
    }

    public void goToMap(Zone zone) {
        if (zone != null) {
            this.removeMobInMap();
            this.zone = zone;
        }
    }

    //xóa mobme khỏi map
    private void removeMobInMap() {
        Message msg;
        try {
            msg = new Message(-95);
            msg.writer().writeByte(7);//type
            msg.writer().writeInt((int) player.id);
            Service.gI().sendMessAllPlayerInMap(this.player, msg);
            msg.cleanup();
        } catch (Exception e) {
        }
    }

    public void mobMeDie() {
        Message msg;
        try {
            msg = new Message(-95);
            msg.writer().writeByte(6);//type
            msg.writer().writeInt((int) player.id);
            Service.gI().sendMessAllPlayerInMap(this.player, msg);
            msg.cleanup();
        } catch (Exception e) {
        }
    }

    @Override
    public synchronized void injured(Player plAtt, long damage, boolean dieWhenHpFull) {
        Message msg;
        try {
            if (damage > point.maxHp / 20) {
                damage = point.maxHp / 20;
            }
            point.hp -= damage;
            if (plAtt != null) {
                String targetLabel = "MobMe " + (this.player != null ? this.player.name : "");
                Service.gI().sendLargeDamageNotify(plAtt, damage, point.hp, targetLabel);
            }
            if (this.player != null && this.player.zone != null) {
                for (Player plReceive : this.player.zone.getPlayers()) {
                    if (plReceive != null && plReceive.getSession() != null) {
                        msg = new Message(-95);
                        msg.writer().writeByte(5);//type
                        msg.writer().writeInt((int) plAtt.id);
                        msg.writer().writeByte(plAtt.playerSkill.skillSelect.template.id); // id skill
                        msg.writer().writeInt(id); //mob id
                        Service.gI().writeStat(msg, plReceive, damage);
                        Service.gI().writeStat(msg, plReceive, point.hp);
                        plReceive.sendMessage(msg);
                        msg.cleanup();
                    }
                }
            }
            if (isDie()) {
                mobMeDie();
                dispose();
            }
        } catch (Exception e) {
        }
    }

    public void dispose() {
        player.mobMe = null;
        this.player = null;
    }
}
