package org.calibreport.probe;

/** Disk-backed format limits. These are safety ceilings, not device guarantees. */
final class BookLimits {
    static final long MIB = 1024L * 1024;
    static final long GIB = 1024L * MIB;
    static final int REFLOW_CHAPTER = 12 * 1024 * 1024;
    static final long PDF_FILE = 2 * GIB;
    static final long EPUB_FILE = 2 * GIB;
    static final long EPUB_EXPANDED = 4 * GIB;
    // AZW3 still uses libmobi native-memory reconstruction. DjVu large files use a disk-backed data pool.
    static final long AZW3_FILE = 128 * MIB;
    static final long DJVU_FILE = 512 * MIB;
    static final long BACKUP_TOTAL = 8 * GIB;
    // Allow ZIP overhead (headers, central directory, deflate expansion).
    static final long BACKUP_ARCHIVE = BACKUP_TOTAL + 64 * MIB;
    private BookLimits() {}
}
