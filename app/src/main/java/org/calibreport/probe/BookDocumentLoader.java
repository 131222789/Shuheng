package org.calibreport.probe;

/** A verified book handle is owned and closed by the caller. */
@FunctionalInterface
interface BookDocumentLoader {
    EpubImporter.Result open(BookLibrary.Entry entry)throws Exception;
}
