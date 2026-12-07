package org.calibreport.probe;

/** Schema 3. Immutable book content keys are intentionally not foreign keys: a deleted
 * book may still have independently retained quotations and captured bibliographic data. */
final class ResearchSchema {
    static final int VERSION=3;
    static final String NAME="shuheng.db";
    static final String[] CREATE={
        "CREATE TABLE books (book_key TEXT PRIMARY KEY NOT NULL, title TEXT NOT NULL, author TEXT NOT NULL, format TEXT NOT NULL, publisher TEXT NOT NULL, language TEXT NOT NULL, published TEXT NOT NULL, uri TEXT NOT NULL, grant_uri TEXT NOT NULL, tags TEXT NOT NULL, details_ready INTEGER NOT NULL CHECK(details_ready IN (0,1)), details_edited INTEGER NOT NULL CHECK(details_edited IN (0,1)), recent INTEGER NOT NULL CHECK(recent>=0), CHECK((uri='' AND grant_uri='') OR (uri LIKE 'content://%' AND grant_uri LIKE 'content://%')))",
        "CREATE INDEX books_recent ON books(recent DESC,title,book_key)",
        "CREATE TABLE quotes (id TEXT PRIMARY KEY NOT NULL, book TEXT NOT NULL, title TEXT NOT NULL, author TEXT NOT NULL, publisher TEXT NOT NULL, published TEXT NOT NULL, language TEXT NOT NULL, format TEXT NOT NULL, chapter TEXT NOT NULL, chapter_title TEXT NOT NULL, start INTEGER NOT NULL CHECK(start>=0), text TEXT NOT NULL, before_text TEXT NOT NULL, after_text TEXT NOT NULL, note TEXT NOT NULL, created INTEGER NOT NULL CHECK(created>0))",
        "CREATE INDEX quotes_source ON quotes(book,chapter,start)",
        "CREATE INDEX quotes_created ON quotes(created DESC,id)",
        "CREATE TABLE quote_groups (name TEXT PRIMARY KEY NOT NULL)",
        "CREATE TABLE quote_memberships (quote_id TEXT NOT NULL REFERENCES quotes(id) ON DELETE CASCADE, group_name TEXT NOT NULL REFERENCES quote_groups(name) ON DELETE RESTRICT, ordinal INTEGER NOT NULL CHECK(ordinal>=0), PRIMARY KEY(quote_id,group_name), UNIQUE(quote_id,ordinal))",
        "CREATE INDEX membership_group ON quote_memberships(group_name)",
        "CREATE TABLE templates (name TEXT PRIMARY KEY NOT NULL, body TEXT NOT NULL, ordinal INTEGER NOT NULL UNIQUE CHECK(ordinal>=0))",
        "CREATE TABLE reading_session (id INTEGER PRIMARY KEY CHECK(id=1), snapshot TEXT NOT NULL, split TEXT)",
        "CREATE TABLE reading_records (book_key TEXT NOT NULL CHECK(length(book_key)=64 AND book_key NOT GLOB '*[^0-9a-f]*'), kind TEXT NOT NULL CHECK(kind IN ('reflow','fixed','ink','stats')), payload TEXT NOT NULL CHECK(length(payload)>0 AND length(payload)<=1000000), PRIMARY KEY(book_key,kind))",
        "CREATE INDEX reading_records_kind ON reading_records(kind,book_key)"
    };
    // Book keys are retained even if the corresponding book is removed from the shelf.
    static final String[] CORPUS_CREATE={
        "CREATE TABLE corpora (id TEXT PRIMARY KEY NOT NULL, name TEXT NOT NULL)",
        "CREATE TABLE corpus_units (corpus_id TEXT NOT NULL REFERENCES corpora(id) ON DELETE CASCADE, book_key TEXT NOT NULL, kind TEXT NOT NULL, selector TEXT NOT NULL, title TEXT NOT NULL, author TEXT NOT NULL, language TEXT NOT NULL, format TEXT NOT NULL, PRIMARY KEY(corpus_id,book_key,kind,selector))",
        "CREATE INDEX corpus_units_book ON corpus_units(book_key)"
    };
    private ResearchSchema(){}
}
