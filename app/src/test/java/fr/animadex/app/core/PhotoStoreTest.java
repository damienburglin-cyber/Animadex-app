package fr.animadex.app.core;

import static org.junit.Assert.assertEquals;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class PhotoStoreTest {
    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();
    File dir;

    @Before
    public void setUp() throws Exception {
        dir = tmp.newFolder("kept");
    }

    static PhotoStore.Kept keep(PhotoStore store, String bytes, long now) throws Exception {
        return store.keep(new ByteArrayInputStream(bytes.getBytes()), "image/jpeg", "2026-11-27T09:14:05+01:00", null, now);
    }

    @Test
    public void t21_theSameBytesAreKeptOnce() throws Exception {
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

    /** A disk that fills up: the n-th file opened writes 10 bytes, then fails like ENOSPC. */
    static PhotoStore.Sink fullAt(int n) {
        int[] opened = { 0 };
        return f -> {
            OutputStream real = new FileOutputStream(f);
            if (++opened[0] < n) return real;
            return new FilterOutputStream(real) {
                int written;

                @Override public void write(int b) throws java.io.IOException {
                    if (++written > 10) throw new IOException("write failed: ENOSPC (No space left on device)");
                    super.write(b);
                }

                @Override public void write(byte[] b, int off, int len) throws java.io.IOException {
                    for (int i = 0; i < len; i++) write(b[off + i]);
                }
            };
        };
    }

    @Test
    public void t22_aFullPhoneKeepsNothingAndLeavesNoPartialFile() throws Exception {
        for (int at = 1; at <= 2; at++) {
            File d = tmp.newFolder("full" + at);
            PhotoStore store = new PhotoStore(d, fullAt(at));
            assertEquals(PhotoStore.Outcome.FULL, keep(store, "a photo bigger than ten bytes", 1764240000000L).outcome);
            assertEquals(0, store.list().size());
            assertEquals("no partial file (failure at file " + at + ")", 0, d.list().length);
        }
        File crashed = tmp.newFolder("crashed");
        new FileOutputStream(new File(crashed, "incoming-1.part")).close();
        new FileOutputStream(new File(crashed, "1764240000000-abcdef.photo")).close();
        new PhotoStore(crashed);
        assertEquals("what a crash left half-written is removed", 0, crashed.list().length);
    }
}
