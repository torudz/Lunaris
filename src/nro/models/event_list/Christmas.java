package nro.models.event_list;

import nro.models.boss.BossID;
import nro.models.event.Event;

public class Christmas extends Event {

    @Override
    public void npc() {
        createNpc(0, 79, 950, 432);   // Làng Aru
        createNpc(7, 79, 853, 432);   // Làng Mori
        createNpc(14, 79, 953, 408);  // Làng Kakarot
    }

    @Override
    public void boss() {
        createBoss(BossID.ONG_GIA_NOEL, 30);
    }
}
