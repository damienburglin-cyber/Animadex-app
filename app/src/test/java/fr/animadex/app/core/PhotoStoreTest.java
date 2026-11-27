package fr.animadex.app.core;

import static org.junit.Assert.assertEquals;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class PhotoStoreTest {
    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();
    File dir;

    @Before
    public void setUp() throws IOException {
        dir = tmp.newFolder("kept");
    }

    static PhotoStore.Kept keep(PhotoStore store, String bytes, long now) throws IOException {
        return store.keep(new ByteArrayInputStream(bytes.getBytes()), "image/jpeg", "2026-11-27T09:14:05+01:00", null, now);
    }

    @Test
    public void t21_theSameBytesAreKeptOnce() throws IOException {
        PhotoStore store = new PhotoStore(dir);
        PhotoStore.Kept first = keep(store, "the same great tit", 1764240000000L);
        assertEquals(PhotoStore.Outcome.KEPT, first.outcome);
        PhotoStore.Kept again = keep(store, "the same great tit", 1764240060000L);
        assertEquals(PhotoStore.Outcome.SAME, again.outcome);
        assertEquals(first.key, again.key);
        assertEquals(1, store.list().size());
        assertEquals("no file left behind", 2, dir.list().length);
        assertEquals(PhotoStore.Outcome.KEPT, keep(store, "another bird", 1764240120000L).outcome);
        assertEquals(2, store.list().size());
    }
}
