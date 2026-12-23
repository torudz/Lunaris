package nro.models.services.shenron;

import nro.models.network.Message;
import nro.models.consts.ConstNpc;
import nro.models.consts.ConstPlayer;
import nro.models.item.Item;
import nro.models.player.Player;
import lombok.Getter;
import lombok.Setter;
import nro.models.map.Zone;
import nro.models.server.Client;
import nro.models.services.ItemService;
import nro.models.services.InventoryService;
import nro.models.services.ItemTimeService;
import nro.models.map.service.NpcService;
import nro.models.services.Service;
import nro.models.services.IntrinsicService;
import nro.models.utils.SkillUtil;
import nro.models.utils.Util;

/**
 *
 * @author By Mr Blue
 * 
 */

public class Shenron_Event {

    @Setter
    @Getter
    private Player player;

    @Setter
    @Getter
    private Zone zone;

    public long playerId;
    public boolean isPlayerDisconnect;
    public byte select;
    public int shenronType;
    public boolean leaveMap;

    public static final byte WISHED = 0;
    public static final byte TIME_UP = 1;

    public static final byte DRAGON_EVENT = 1;

    public long lastTimeShenronWait;
    public static int timeResummonShenron = 60000;
    public static int timeShenronWait = 300_000;

    private static final short NOEL_BACK_ITEM_ID = 1831; // Đeo lưng Kẹo Noel (type 11)
    private static final long WISH_6_MIN_POWER = 60_000_000_000L;
    private static final int WISH_6_MIN_WISHES = 20;
    private static final int WISH_6_RUBY_REWARD = 1200;

    public static final String SHENRONEVENT_SAY
            = "Ta sẽ ban cho ngươi một điều ước, ngươi có 5 phút, hãy chọn đi:\n"
            + "1) Đổi kỹ năng 3 và 4 của đệ tử\n"
            + "(Lưu ý: Kỹ năng mới có cấp 1 và vẫn có thể trùng lại với kỹ năng vốn có).\n"
            + "2) Thay đổi nội tại.\n"
            + "3) Cải trang siêu thần hạn dùng 90 ngày.\n"
            + "4) Cải trang Black Gohan Rose hạn dùng 90 ngày.\n"
            + "5) Đeo lưng Kẹo Noel hạn dùng hoặc vĩnh viễn.\n"
            + "6) Nhận 1200 hồng ngọc (1 lần duy nhất, yêu cầu sức mạnh 60 tỉ và đã ước rồng băng trên 20 lần).";

    public static final String[] SHENRON_WISHES_5
            = new String[]{"Điều ước 1", "Điều ước 2", "Điều ước 3", "Điều ước 4", "Điều ước 5"};
    public static final String[] SHENRON_WISHES
            = new String[]{"Điều ước 1", "Điều ước 2", "Điều ước 3", "Điều ước 4", "Điều ước 5", "Điều ước 6"};

    public boolean shenronLeave;

    public void update() {
        try {
            if (!shenronLeave) {
                if (isPlayerDisconnect) {
                    Player pl = Client.gI().getPlayer(playerId);
                    if (pl != null) {
                        player = pl;
                        if (player.zone != null && player.zone.map.mapId != 0 && player.zone.map.mapId != 7 && player.zone.map.mapId != 14
                                && player.zone.map.mapId != 21 && player.zone.map.mapId != 22 && player.zone.map.mapId != 23) {
                            player.shenronEvent = this;
                            zone = player.zone;
                            player.idMark.setShenronType(shenronType);
                            isPlayerDisconnect = false;
                            reSummonShenron();
                        }
                    }
                }
                if (Util.canDoWithTime(lastTimeShenronWait, timeShenronWait)) {
                    leaveMap = true;
                    NpcService.gI().createMenuRongThieng(player, ConstNpc.IGNORE_MENU, "Còn cái nịt =))\nCó không ước mất đừng tìm.", "Xin vĩnh biệt cụ........");
                    shenronLeave();
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public void reSummonShenron() {
        activeShenron(true, DRAGON_EVENT);
        sendBlackGokuhesShenron();
    }

    public void sendBlackGokuhesShenron() {
        int wishCount = player.itemEvent != null ? player.itemEvent.noelWishCount : 0;
        boolean canWish6 = player.nPoint != null
                && player.nPoint.power >= WISH_6_MIN_POWER
                && wishCount > WISH_6_MIN_WISHES
                && player.itemEvent != null
                && !player.itemEvent.receivedNoelWish6Ruby;
        String text = SHENRONEVENT_SAY + "\n(Đã ước " + wishCount + " lần)";
        String[] wishes = canWish6 ? SHENRON_WISHES : SHENRON_WISHES_5;
        NpcService.gI().createMenuRongThieng(player, ConstNpc.SHOW_SHENRON_EVENT_CONFIRM, text, wishes);
    }

    public void showConfirmShenron(byte select) {
        if (select < 0 || select >= SHENRON_WISHES.length) {
            return;
        }
        this.select = select;
        String wish = null;
        switch (player.idMark.getShenronType()) {
            case 0:
                wish = SHENRON_WISHES[select];
                break;
        }
        NpcService.gI().createMenuRongThieng(player, ConstNpc.SHENRON_EVENT_CONFIRM, "Ngươi có chắc muốn ước?", wish, "Từ chối");
    }

    public void activeShenron(boolean appear, byte type) {
        Message msg;
        try {
            msg = new Message(-83);
            msg.writer().writeByte(appear ? 0 : (byte) 1);
            if (appear) {
                msg.writer().writeShort(player.zone.map.mapId);
                msg.writer().writeShort(player.zone.map.bgId);
                msg.writer().writeByte(player.zone.zoneId);
                msg.writer().writeInt((int) player.id);
                msg.writer().writeUTF("null");
                msg.writer().writeShort(player.location.x);
                msg.writer().writeShort(player.location.y);
                msg.writer().writeByte(type);
                playerId = player.id;
                shenronType = player.idMark.getShenronType();
                zone.shenronType = shenronType;
                lastTimeShenronWait = System.currentTimeMillis();
                player.isShenronAppear = true;
            }
            Service.gI().sendMessAllPlayerInMap(player, msg);
        } catch (Exception e) {
        }
    }

    public void confirmWish() {
        switch (player.idMark.getShenronType()) {
            case 0:
                switch (this.select) {
                     case 0: //thay chiêu 3-4 đệ tử
                        if (player.pet != null) {
                            if (player.pet.playerSkill.skills.get(2).skillId != -1) {
                                player.pet.openSkill3();
                                if (player.pet.playerSkill.skills.get(3).skillId != -1) {
                                    player.pet.openSkill4();
                                }
                            } else {
                                Service.gI().sendThongBao(player, "Ít nhất đệ tử ngươi phải có chiêu 3 chứ!");
                                sendBlackGokuhesShenron();
                                return;
                            }
                        } else {
                            Service.gI().sendThongBao(player, "Ngươi làm gì có đệ tử?");
                            sendBlackGokuhesShenron();
                            return;
                        }
                        break;
                    case 1:
                        if (player.getSession().player.nPoint.power >= 10_000_000_000L) {
                        IntrinsicService.gI().doinoitai(player);
                          } else {
                            Service.gI().sendThongBao(player, "10 Tỷ Sức Mạnh?");
                            sendBlackGokuhesShenron();
                            return;
                        }
                        break;
                        
                    case 2:
                        if (InventoryService.gI().getCountEmptyBag(player) > 0) {
                            byte gender = this.player.gender;
                            Item avtVip = ItemService.gI().createNewItem((short) (gender == ConstPlayer.TRAI_DAT ? 905
                                    : gender == ConstPlayer.NAMEC ? 907 : 911));
                            avtVip.itemOptions.add(new Item.ItemOption(50, 22));
                            avtVip.itemOptions.add(new Item.ItemOption(47, 400));
                            avtVip.itemOptions.add(new Item.ItemOption(108, 30));
                            avtVip.itemOptions.add(new Item.ItemOption(33, 1));
                            avtVip.itemOptions.add(new Item.ItemOption(30, 0));
                            avtVip.itemOptions.add(new Item.ItemOption(93, 90));
                            InventoryService.gI().addItemBag(player, avtVip);
                            InventoryService.gI().sendItemBags(player);
                        } else {
                            Service.gI().sendThongBao(player, "Hành trang đã đầy");
                            reSummonShenron();
                            return;
                        }
                        break;
                    case 3:
                        if (InventoryService.gI().getCountEmptyBag(player) > 0) {
                            byte gender = this.player.gender;
                            Item avtVip = ItemService.gI().createNewItem((short) (gender == ConstPlayer.TRAI_DAT ? 883
                                    : gender == ConstPlayer.NAMEC ? 883 : 883));
                            avtVip.itemOptions.add(new Item.ItemOption(50, 24));
                            avtVip.itemOptions.add(new Item.ItemOption(14, 3));
                            avtVip.itemOptions.add(new Item.ItemOption(103, 19));
                            avtVip.itemOptions.add(new Item.ItemOption(80, 10));
                            avtVip.itemOptions.add(new Item.ItemOption(30, 0));
                            avtVip.itemOptions.add(new Item.ItemOption(93, 90));
                            InventoryService.gI().addItemBag(player, avtVip);
                            InventoryService.gI().sendItemBags(player);
                        } else {
                            Service.gI().sendThongBao(player, "Hành trang đã đầy");
                            reSummonShenron();
                            return;
                        }
                        break;
                    case 4: // Đeo Lưng Kẹo Noel (HSD 15-30 ngày, có cơ hội vĩnh viễn)
                        if (InventoryService.gI().getCountEmptyBag(player) > 0) {
                            Item backNoel = ItemService.gI().createNewItem(NOEL_BACK_ITEM_ID);
                            backNoel.itemOptions.add(new Item.ItemOption(50, 16));
                            backNoel.itemOptions.add(new Item.ItemOption(77, 15));
                            backNoel.itemOptions.add(new Item.ItemOption(103, 15));
                            backNoel.itemOptions.add(new Item.ItemOption(204, 17));
                            backNoel.itemOptions.add(new Item.ItemOption(30, 0));
                            if (!Util.isTrue(10, 100)) {
                                backNoel.itemOptions.add(new Item.ItemOption(93, Util.nextInt(15, 30)));
                            }
                            InventoryService.gI().addItemBag(player, backNoel);
                            InventoryService.gI().sendItemBags(player);
                            Service.gI().sendThongBao(player, "Bạn nhận được " + backNoel.template.name + "!");
                        } else {
                            Service.gI().sendThongBao(player, "Hành trang đã đầy");
                            reSummonShenron();
                            return;
                        }
                        break;
                    case 5: // 1.200 Ngọc Hồng (60 tỷ SM, > 20 bộ, 1 lần duy nhất)
                        if (player.itemEvent.receivedNoelWish6Ruby) {
                            Service.gI().sendThongBao(player, "Bạn đã nhận phần thưởng này rồi!");
                            sendBlackGokuhesShenron();
                            return;
                        }
                        if (player.nPoint.power < WISH_6_MIN_POWER) {
                            Service.gI().sendThongBao(player, "Cần đạt từ 60 tỷ sức mạnh để nhận điều ước này!");
                            sendBlackGokuhesShenron();
                            return;
                        }
                        if (player.itemEvent.noelWishCount <= WISH_6_MIN_WISHES) {
                            Service.gI().sendThongBao(player, "Bạn cần ước trên 20 bộ Ngọc Rồng Băng (hiện tại: " + player.itemEvent.noelWishCount + ")!");
                            sendBlackGokuhesShenron();
                            return;
                        }
                        player.itemEvent.markWish6RubyReceived();
                        player.inventory.ruby += WISH_6_RUBY_REWARD;
                        Service.gI().sendMoney(player);
                        Service.gI().sendThongBao(player, "Chúc mừng! Bạn nhận được " + WISH_6_RUBY_REWARD + " Ngọc Hồng!");
                        break;
                    case 99: //quần đang đeo lên 1 cấp
                        Item item = this.player.inventory.itemsBody.get(1);
                        if (item.isNotNullItem()) {
                            int level = 0;
                            for (Item.ItemOption io : item.itemOptions) {
                                if (io.optionTemplate.id == 72) {
                                    level = io.param;
                                    if (level < 7) {
                                        io.param++;
                                    }
                                    break;
                                }
                            }
                            if (level < 7) {
                                if (level == 0) {
                                    item.itemOptions.add(new Item.ItemOption(72, 1));
                                }
                                for (Item.ItemOption io : item.itemOptions) {
                                    if (InventoryService.gI().optionCanUpgrade(io.optionTemplate.id)) {
                                        io.param += (io.param * 10 / 100);
                                    }
                                }
                                InventoryService.gI().sendItemBody(player);
                            } else {
                                Service.gI().sendThongBao(player, "Quần của ngươi đã đạt cấp tối đa");
                                sendBlackGokuhesShenron();
                                return;
                            }
                        } else {
                            Service.gI().sendThongBao(player, "Ngươi hiện tại có mang quần đâu");
                            sendBlackGokuhesShenron();
                            return;
                        }
                }
                break;
        }
        if (player != null && player.itemEvent != null) {
            player.itemEvent.recordWishDone();
        }
        shenronLeave();
    }

    public void shenronLeave() {
        if (!shenronLeave) {
            shenronLeave = true;
            if (player != null && player.zone != null) {
                player.shenronEvent = null;
                if (!leaveMap) {
                    NpcService.gI().createTutorial(player, 0, "Điều ước của ngươi đã được thực hiện...tạm biệt");
                }
                activeShenron(false, DRAGON_EVENT);
                player.isShenronAppear = false;
                select = -1;
            }
            zone.shenronType = -1;
            player.lastTimeShenronAppeared = System.currentTimeMillis();
            Shenron_Manager.gI().remove(this);
        }
    }
}
