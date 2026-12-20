package nro.models.event_list;

import nro.models.boss.BossID;
import nro.models.consts.ConstNpc;
import nro.models.event.Event;

public class Summer extends Event {

    @Override
    public void npc() {
        createNpc(0, ConstNpc.XE_NUOC_MIA, 950, 432);   // Làng Aru
        createNpc(7, ConstNpc.XE_NUOC_MIA, 853, 432);   // Làng Mori
        createNpc(14, ConstNpc.XE_NUOC_MIA, 953, 408);  // Làng Kakarot
    }

    @Override
    public void boss() {
        createBoss(BossID.MAT_TROI, 20);
    }
}
