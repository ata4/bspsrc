package info.ata4.bspsrc.decompiler.modules.entity;

import info.ata4.bspsrc.lib.entity.Entity;
import info.ata4.bspsrc.lib.entity.KeyValue;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class RenderColorOrderTest {

    @Test
    void amountComesImmediatelyBeforeColor() {
        Entity ent = new Entity(List.of(
                new KeyValue("classname", "env_fade"),
                new KeyValue("origin", "-5688 1371 256"),
                new KeyValue("rendercolor", "255 255 255"),
                new KeyValue("renderamt", "255"),
                new KeyValue("duration", "4")
        ));

        EntitySource.orderRenderAmtBeforeColor(ent);

        List<String> keys = new ArrayList<>(ent.getKeys());
        assertEquals(
                List.of("origin", "renderamt", "rendercolor", "duration"),
                keys
        );
        assertEquals("255", ent.getValue("renderamt"));
        assertEquals("255 255 255", ent.getValue("rendercolor"));
    }

    @Test
    void alreadyOrderedEntityStaysPut() {
        Entity ent = new Entity(List.of(
                new KeyValue("classname", "prop_dynamic"),
                new KeyValue("renderamt", "255"),
                new KeyValue("rendercolor", "255 255 255"),
                new KeyValue("model", "models/blackout.mdl")
        ));

        EntitySource.orderRenderAmtBeforeColor(ent);

        assertEquals(
                List.of("renderamt", "rendercolor", "model"),
                new ArrayList<>(ent.getKeys())
        );
    }

    @Test
    void colorWithoutAmountIsUnchanged() {
        Entity ent = new Entity(List.of(
                new KeyValue("classname", "env_fade"),
                new KeyValue("rendercolor", "255 255 255"),
                new KeyValue("duration", "4")
        ));

        EntitySource.orderRenderAmtBeforeColor(ent);

        assertFalse(ent.hasKey("renderamt"));
        assertEquals(
                List.of("rendercolor", "duration"),
                new ArrayList<>(ent.getKeys())
        );
    }
}
