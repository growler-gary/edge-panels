package island.singh.edgepanel;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class MedRulesTest {
    @Test
    public void mineralsAndBinders() {
        assertTrue(MedRules.mineral("Ferrous sulfate"));
        assertTrue(MedRules.mineral("Calcium"));
        assertFalse(MedRules.mineral("Vitamin D3"));
        assertFalse(MedRules.mineral("Ashwagandha"));
        assertTrue(MedRules.bindsMinerals("levothyroxine"));
        assertFalse(MedRules.bindsMinerals("ibuprofen"));
    }

    @Test
    public void labelTextMentionBecomesAWarning() {
        List<String> notes = MedRules.notes(
                "warfarin", "Do not use with ibuprofen.", false, false, new int[] {8 * 60},
                "Example Ibuprofen", "ibuprofen", false, false, new int[] {20 * 60});
        assertFalse(notes.isEmpty());
        assertTrue(notes.get(0).toLowerCase().contains("ibuprofen"));
        assertTrue(notes.get(0).toLowerCase().contains("pharmacist"));
    }

    @Test
    public void closeMineralAndThyroidWarns() {
        List<String> notes = MedRules.notes(
                "Example Iron", "", true, false, new int[] {8 * 60},
                "Example Levothyroxine", "levothyroxine", false, true, new int[] {7 * 60 + 15});
        assertFalse(notes.isEmpty());
        assertTrue(notes.get(0).toLowerCase().contains("hours"));
    }
}
