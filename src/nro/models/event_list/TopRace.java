package nro.models.event_list;

import nro.models.consts.ConstNpc;
import nro.models.event.Event;

public class TopRace extends Event {

    @Override
    public void npc() {
        createNpc(0, ConstNpc.WHIS, 715, 431);   // Làng Aru
        createNpc(7, ConstNpc.WHIS, 530, 431);   // Làng Mori
        createNpc(14, ConstNpc.WHIS, 625, 408);  // Làng Kakarot
    }
}
