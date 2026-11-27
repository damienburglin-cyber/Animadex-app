package fr.animadex.app.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.TimeZone;
import org.junit.Test;

public class DatesTest {
    static final TimeZone PARIS = TimeZone.getTimeZone("Europe/Paris");

    @Test
    public void t24_takenAtIsIso8601WithTheOffsetFromTheClockOrTheExif() throws Exception {
        assertEquals("2026-11-27T09:14:05+01:00", Dates.iso(1795767245000L, PARIS));
        assertEquals("2026-07-14T08:00:00+02:00", Dates.iso(1784008800000L, PARIS));
        assertEquals("2026-11-27T09:14:05+01:00", Dates.fromExif("2026:11:27 09:14:05", "+01:00", PARIS));
        assertEquals("2026-11-27T09:14:05-05:00", Dates.fromExif("2026:11:27 09:14:05", "-05:00", PARIS));
        assertEquals("2026-11-27T09:14:05+01:00", Dates.fromExif("2026:11:27 09:14:05", null, PARIS));
        assertEquals("2026-07-14T08:00:00+02:00", Dates.fromExif("2026:07:14 08:00:00", "", PARIS));
        assertNull(Dates.fromExif("0000:00:00 00:00:00", null, PARIS));
        assertNull(Dates.fromExif("    :  :     :  :  ", null, PARIS));
        assertNull(Dates.fromExif(null, "+01:00", PARIS));
    }
}
