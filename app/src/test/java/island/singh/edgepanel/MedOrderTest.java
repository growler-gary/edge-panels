package island.singh.edgepanel;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;

public class MedOrderTest {
    @Test
    public void earliestReminderFirstAndUntimedLast() {
        List<MedStore.Med> meds = new ArrayList<>();
        meds.add(med("Zinc", true));
        meds.add(med("Evening", false, 21 * 60));
        meds.add(med("No time", false));
        meds.get(2).minutes = null;
        meds.add(med("Morning", false, 8 * 60));
        meds.add(med("Split", false, 22 * 60, 7 * 60));
        meds.add(med("Alpha", false, 8 * 60));
        meds.add(med("As needed later", true, 15 * 60));
        Collections.sort(meds, MedStore.DISPLAY_ORDER);
        assertEquals("Split", meds.get(0).name);
        assertEquals("Alpha", meds.get(1).name);
        assertEquals("Morning", meds.get(2).name);
        assertEquals("As needed later", meds.get(3).name);
        assertEquals("Evening", meds.get(4).name);
        assertEquals("No time", meds.get(5).name);
        assertEquals("Zinc", meds.get(6).name);
        assertEquals(7 * 60, MedStore.earliestMinute(meds.get(0)));
        assertEquals(-1, MedStore.earliestMinute(meds.get(5)));
        assertEquals(-1, MedStore.earliestMinute(meds.get(6)));
    }

    private static MedStore.Med med(String name, boolean asNeeded, int... minutes) {
        MedStore.Med med = new MedStore.Med();
        med.id = name;
        med.name = name;
        med.asNeeded = asNeeded;
        med.minutes = minutes;
        return med;
    }
}
