package org.calibreport.probe;
import java.io.IOException;
/** Verified, worker-owned PDF text projection; no Android UI dependencies. */
interface PdfTextDocument extends AutoCloseable {
    String bookKey(); int count(); String pageText(int page)throws IOException; void close();
    interface Loader { PdfTextDocument open(BookLibrary.Entry entry)throws Exception; }
}
