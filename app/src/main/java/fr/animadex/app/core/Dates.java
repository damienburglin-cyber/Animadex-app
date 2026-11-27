package fr.animadex.app.core;

import java.text.ParsePosition;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;
import java.util.regex.Pattern;

/* takenAt of a kept photo: ISO 8601 with the offset (docs/bridge.md), from the clock or the EXIF of a gallery photo.
   java.time only exists from Android 8 (API 26): SimpleDateFormat, whose X pattern exists from API 24. */
public final class Dates {
    private static final Pattern OFFSET = Pattern.compile("[+-]\\d\\d:\\d\\d");

    private Dates() { }

    public static String iso(long millis, TimeZone tz) {
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US);
        f.setTimeZone(tz);
        return f.format(new Date(millis));
    }

    /** EXIF DateTimeOriginal ("2026:11:27 09:14:05") and OffsetTimeOriginal ("+01:00", often absent: then the
        phone's time zone). Null when the EXIF date is missing or unreadable: the import date is used instead. */
    public static String fromExif(String dateTime, String offset, TimeZone tz) {
        if (dateTime == null) return null;
        SimpleDateFormat p = new SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US);
        p.setLenient(false);
        boolean hasOffset = offset != null && OFFSET.matcher(offset.trim()).matches();
        p.setTimeZone(hasOffset ? TimeZone.getTimeZone("GMT" + offset.trim()) : tz);
        ParsePosition at = new ParsePosition(0);
        Date d = p.parse(dateTime.trim(), at);
        if (d == null || at.getIndex() != dateTime.trim().length()) return null;
        return iso(d.getTime(), p.getTimeZone());
    }
}
