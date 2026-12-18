package island.singh.edgepanel;

import org.junit.Test;

import java.util.Calendar;
import java.util.TimeZone;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class QuoteTest {
    @Test
    public void blankTickerFallsBackToSpcx() {
        assertEquals("SPCX", Quote.DEFAULT_TICKER);
        assertEquals("SPCX", Quote.normalize(null));
        assertEquals("SPCX", Quote.normalize("  "));
        assertEquals("SPCX", Quote.normalize("spcx"));
        assertEquals("BRK.B", Quote.normalize(" brk.b "));
        assertEquals("SPCX", Quote.normalize("!!!"));
    }

    @Test
    public void refreshIsFasterWhileTheMarketIsOpen() {
        assertEquals(60_000L, Quote.refreshMillis("REGULAR"));
        assertEquals(5L * 60_000L, Quote.refreshMillis("PRE"));
        assertEquals(5L * 60_000L, Quote.refreshMillis("POST"));
        assertEquals(30L * 60_000L, Quote.refreshMillis("CLOSED"));
        assertEquals(30L * 60_000L, Quote.refreshMillis(""));
        Quote bad = Quote.problem("NOPE", "unknown", 1L);
        assertEquals(30L * 60_000L, Quote.nextDelay(bad));
        Quote offline = Quote.problem("SPCX", "offline", 1L);
        assertEquals(2L * 60_000L, Quote.nextDelay(offline));
    }

    @Test
    public void sessionFollowsNewYorkHours() {
        assertEquals("PRE", Quote.sessionFromClock(ny(2026, 12, 16, 8, 0)));
        assertEquals("PRE", Quote.sessionFromClock(ny(2026, 12, 16, 9, 29)));
        assertEquals("REGULAR", Quote.sessionFromClock(ny(2026, 12, 16, 9, 30)));
        assertEquals("REGULAR", Quote.sessionFromClock(ny(2026, 12, 16, 15, 59)));
        assertEquals("POST", Quote.sessionFromClock(ny(2026, 12, 16, 16, 0)));
        assertEquals("POST", Quote.sessionFromClock(ny(2026, 12, 16, 19, 59)));
        assertEquals("CLOSED", Quote.sessionFromClock(ny(2026, 12, 16, 20, 0)));
        assertEquals("CLOSED", Quote.sessionFromClock(ny(2026, 12, 16, 3, 59)));
        assertEquals("PRE", Quote.sessionFromClock(ny(2026, 12, 16, 4, 0)));
        assertEquals("CLOSED", Quote.sessionFromClock(ny(2026, 12, 19, 10, 0)));
        assertEquals("CLOSED", Quote.sessionFromClock(ny(2026, 12, 20, 10, 0)));
        assertEquals("PRE", Quote.sessionFromClock(ny(2026, 7, 15, 8, 0)));
        assertEquals("REGULAR", Quote.sessionFromClock(ny(2026, 7, 15, 10, 0)));
    }

    @Test
    public void parsesRegularAndAfterHours() {
        String body = "{"
                + "\"FormattedQuoteResult\":{\"FormattedQuote\":[{"
                + "\"symbol\":\"SPCX\",\"code\":0,\"last\":\"147.21\","
                + "\"change\":\"-2.04\",\"change_pct\":\"-1.37%\","
                + "\"curmktstatus\":\"POST_MKT\","
                + "\"ExtendedMktQuote\":{\"type\":\"POST_MKT\",\"last\":\"147.30\","
                + "\"change\":\"+0.09\",\"change_pct\":\"+0.06%\"}"
                + "}]}}";
        Quote q = Quote.parse("SPCX", body, ny(2026, 12, 16, 18, 41));
        assertNull(q.problem);
        assertEquals("SPCX", q.symbol);
        assertEquals(147.21, q.price, 0.001);
        assertEquals(-2.04, q.change, 0.001);
        assertEquals(-1.37, q.changePercent, 0.001);
        assertEquals(147.30, q.extendedPrice, 0.001);
        assertEquals(0.09, q.extendedChange, 0.001);
        assertEquals("POST", q.session);
        assertEquals("$147.21", q.panelPrice());
        assertEquals("-2.04", q.panelChangeAmount());
        assertEquals("-1.37%", q.panelChangePercent());
        assertEquals("", q.panelNote());
        assertTrue(q.notificationTitle().contains("147.30"));
        assertTrue(q.notificationText().contains("After hours"));
        assertTrue(q.notificationText().contains("Day -2.04"));
        assertTrue(q.notificationText().contains("-1.37%"));
    }

    @Test
    public void panelSkipsThePreMarketLine() {
        String body = "{"
                + "\"FormattedQuoteResult\":{\"FormattedQuote\":[{"
                + "\"symbol\":\"SPCX\",\"code\":0,\"last\":\"147.21\","
                + "\"change\":\"-2.04\",\"change_pct\":\"-1.37%\","
                + "\"curmktstatus\":\"PRE_MKT\","
                + "\"ExtendedMktQuote\":{\"type\":\"PRE_MKT\",\"last\":\"146.10\","
                + "\"change\":\"-1.11\",\"change_pct\":\"-0.75%\"}"
                + "}]}}";
        Quote q = Quote.parse("SPCX", body, ny(2026, 12, 16, 8, 15));
        assertNull(q.problem);
        assertEquals("PRE", q.session);
        assertEquals(146.10, q.extendedPrice, 0.001);
        assertEquals("$147.21", q.panelPrice());
        assertEquals("-2.04", q.panelChangeAmount());
        assertEquals("-1.37%", q.panelChangePercent());
        assertEquals("", q.panelNote());
        assertTrue(q.notificationTitle().contains("146.10"));
        assertTrue(q.notificationText().contains("Pre-market"));
        assertTrue(q.notificationText().contains("Day -2.04"));

        Quote stale = new Quote("SPCX", 147.21, -2.04, -1.37, 146.10, -1.11, -0.75,
                "PRE", 1L, "offline");
        assertEquals("$147.21", stale.panelPrice());
        assertEquals("Offline", stale.panelNote());
        assertTrue(stale.notificationText().contains("Pre-market"));
        assertTrue(stale.notificationText().contains("Offline"));
    }

    @Test
    public void hidesExtendedPriceDuringTheRegularSession() {
        String body = "{"
                + "\"FormattedQuoteResult\":{\"FormattedQuote\":[{"
                + "\"symbol\":\"SPCX\",\"code\":0,\"last\":\"150.00\","
                + "\"change\":\"+1.25\",\"change_pct\":\"+0.84%\","
                + "\"curmktstatus\":\"REG_MKT\","
                + "\"ExtendedMktQuote\":{\"last\":\"151.00\",\"change\":\"+1.00\",\"change_pct\":\"+0.66%\"}"
                + "}]}}";
        Quote q = Quote.parse("spcx", body, ny(2026, 12, 16, 11, 0));
        assertNull(q.extendedPrice);
        assertEquals("REGULAR", q.session);
        assertEquals("+1.25", q.panelChangeAmount());
        assertEquals("+0.84%", q.panelChangePercent());
        assertEquals("", q.panelNote());
    }

    @Test
    public void badTickerAndGarbageAreQuiet() {
        String missing = "{\"FormattedQuoteResult\":{\"FormattedQuote\":[{\"symbol\":\"ZZZZ\",\"code\":1}]}}";
        Quote bad = Quote.parse("ZZZZ", missing, ny(2026, 12, 16, 11, 0));
        assertEquals("unknown", bad.problem);
        assertNull(bad.price);
        assertEquals("No quote", bad.panelPrice());
        assertEquals("No quote for this symbol.", bad.notificationText());

        Quote junk = Quote.parse("SPCX", "<html>nope</html>", ny(2026, 12, 16, 11, 0));
        assertEquals("offline", junk.problem);
        assertEquals("Offline", junk.panelPrice());

        Quote empty = Quote.parse("SPCX", "", 1L);
        assertEquals("offline", empty.problem);
    }

    private static long ny(int year, int month, int day, int hour, int minute) {
        Calendar c = Calendar.getInstance(TimeZone.getTimeZone("America/New_York"));
        c.set(Calendar.YEAR, year);
        c.set(Calendar.MONTH, month - 1);
        c.set(Calendar.DAY_OF_MONTH, day);
        c.set(Calendar.HOUR_OF_DAY, hour);
        c.set(Calendar.MINUTE, minute);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }
}
