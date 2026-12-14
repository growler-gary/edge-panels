package island.singh.edgepanel;

import org.junit.Test;

import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ScheduleAdvisorTest {
    private final ScheduleAdvisor.Day day = new ScheduleAdvisor.Day(7 * 60, 8 * 60, 12 * 60 + 30, 18 * 60 + 30, 22 * 60 + 30);

    @Test
    public void withFoodUsesBreakfast() {
        ScheduleAdvisor.Plan plan = suggest("Example Ibuprofen", "Take 1 tablet with food once daily", false, false);
        assertEquals(1, plan.doses.size());
        assertEquals(8 * 60, plan.doses.get(0).minute);
        assertTrue(plan.doses.get(0).reason.toLowerCase().contains("food"));
        assertTrue(plan.doses.get(0).reason.toLowerCase().contains("breakfast"));
    }

    @Test
    public void beforeBreakfastIsEarlier() {
        ScheduleAdvisor.Plan plan = suggest("Example Levothyroxine", "Take 1 tablet before breakfast", false, true);
        assertEquals(7 * 60 + 15, plan.doses.get(0).minute);
        assertTrue(plan.doses.get(0).reason.toLowerCase().contains("breakfast"));
    }

    @Test
    public void bedtimeStaysAtBed() {
        ScheduleAdvisor.Plan plan = suggest("Example Melatonin", "Take 1 tablet at bedtime", false, false);
        assertEquals(22 * 60 + 30, plan.doses.get(0).minute);
    }

    @Test
    public void drowsyMovesToBedtime() {
        LabelFacts hints = new LabelFacts();
        hints.drowsy = true;
        ScheduleAdvisor.Plan plan = ScheduleAdvisor.suggest("Example Night Aid", "Take 1 tablet daily", hints, false, false, day, Collections.emptyList());
        assertEquals(22 * 60 + 30, plan.doses.get(0).minute);
        assertTrue(plan.doses.get(0).reason.toLowerCase().contains("sleepy"));
    }

    @Test
    public void morningDirectionsWinOverDrowsiness() {
        LabelFacts hints = new LabelFacts();
        hints.drowsy = true;
        ScheduleAdvisor.Plan plan = ScheduleAdvisor.suggest("Example Tablet", "Take 1 tablet in the morning", hints, false, false, day, Collections.emptyList());
        assertEquals(8 * 60, plan.doses.get(0).minute);
        assertFalse(plan.warnings.isEmpty());
    }

    @Test
    public void stimulatingStaysInTheMorning() {
        LabelFacts hints = new LabelFacts();
        hints.stimulating = true;
        ScheduleAdvisor.Plan plan = ScheduleAdvisor.suggest("Example Tablet", "Take 1 tablet daily", hints, false, false, day, Collections.emptyList());
        assertEquals(7 * 60, plan.doses.get(0).minute);
        assertTrue(plan.doses.get(0).reason.toLowerCase().contains("awake"));
    }

    @Test
    public void twiceDailyUsesBreakfastAndDinner() {
        ScheduleAdvisor.Plan plan = suggest("Example Tablet", "Take 1 tablet twice daily with food", false, false);
        assertEquals(2, plan.doses.size());
        assertEquals(8 * 60, plan.doses.get(0).minute);
        assertEquals(18 * 60 + 30, plan.doses.get(1).minute);
    }

    @Test
    public void everyEightHoursRunsAroundTheClock() {
        ScheduleAdvisor.Plan plan = suggest("Example Antibiotic", "Take 1 tablet every 8 hours", false, false);
        assertEquals(3, plan.doses.size());
        assertEquals(7 * 60, plan.doses.get(0).minute);
        assertEquals(15 * 60, plan.doses.get(1).minute);
        assertEquals(23 * 60, plan.doses.get(2).minute);
    }

    @Test
    public void symptomDosingIsAsNeeded() {
        ScheduleAdvisor.Plan plan = suggest("Example Ibuprofen", "Take 1 tablet every 4 to 6 hours while symptoms persist", false, false);
        assertTrue(plan.asNeeded);
        assertEquals(0, plan.doses.size());
    }

    @Test
    public void ironMovesAwayFromThyroidMedicine() {
        ScheduleAdvisor.Other thyroid = new ScheduleAdvisor.Other("Example Levothyroxine", new int[] {7 * 60 + 15}, false, true);
        ScheduleAdvisor.Plan plan = ScheduleAdvisor.suggest("Example Iron", "Take 1 tablet daily", null, true, false, day, List.of(thyroid));
        assertEquals(1, plan.doses.size());
        assertTrue(MedTime.gap(plan.doses.get(0).minute, 7 * 60 + 15) >= 240);
        assertTrue(plan.doses.get(0).reason.toLowerCase().contains("hours"));
    }

    @Test
    public void noDirectionsUsesBreakfast() {
        ScheduleAdvisor.Plan plan = suggest("Example Vitamin", "", false, false);
        assertEquals(8 * 60, plan.doses.get(0).minute);
        assertTrue(plan.doses.get(0).reason.toLowerCase().contains("breakfast"));
    }

    private ScheduleAdvisor.Plan suggest(String name, String directions, boolean mineral, boolean binds) {
        return ScheduleAdvisor.suggest(name, directions, null, mineral, binds, day, Collections.emptyList());
    }
}
