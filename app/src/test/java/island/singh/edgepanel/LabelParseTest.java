package island.singh.edgepanel;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class LabelParseTest {
    @Test
    public void readsABottleLabel() {
        String raw = "EXAMPLE PHARMACY\n"
                + "IBUPROFEN\n"
                + "200 mg tablets\n"
                + "Take 1 tablet with food\n"
                + "Qty: 30\n"
                + "Refills: 2\n";
        LabelParse.Draft d = LabelParse.parse(raw);
        assertEquals("Ibuprofen", d.name);
        assertEquals("200 mg", d.strength);
        assertEquals("Take 1 tablet with food", d.directions);
        assertEquals(Integer.valueOf(30), d.count);
        assertEquals(Integer.valueOf(2), d.refills);
        assertEquals(1, d.perDose);
    }

    @Test
    public void readsAOneLinePrescription() {
        LabelParse.Draft d = LabelParse.parse(
                "Lisinopril 10 mg tablets Take 1 tablet by mouth once daily Qty 90 Refills 3");
        assertEquals("Lisinopril", d.name);
        assertEquals("10 mg", d.strength);
        assertEquals(Integer.valueOf(90), d.count);
        assertEquals(Integer.valueOf(3), d.refills);
        assertEquals(1, d.perDose);
    }

    @Test
    public void readsASupplement() {
        LabelParse.Draft d = LabelParse.parse(
                "Supplement Facts\nVITAMIN D3\n2000 IU\nTake 1 softgel daily\n");
        assertEquals("Vitamin D3", d.name);
        assertEquals("2000 IU", d.strength);
        assertEquals("Take 1 softgel daily", d.directions);
    }

    @Test
    public void readsTwoCapsulesAndNoRefills() {
        LabelParse.Draft d = LabelParse.parse(
                "ASHWAGANDHA BLEND\n500 mg\nSuggested use\nTake 2 capsules twice daily\nNo refills\n");
        assertEquals("Ashwagandha Blend", d.name);
        assertEquals("500 mg", d.strength);
        assertEquals(2, d.perDose);
        assertEquals(Integer.valueOf(0), d.refills);
    }

    @Test
    public void emptyTextStaysBlank() {
        LabelParse.Draft d = LabelParse.parse("   ");
        assertEquals("", d.name);
        assertNull(d.count);
        assertEquals(1, d.perDose);
    }
}
