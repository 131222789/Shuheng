package org.calibreport.probe;

/** Immutable asset IDs, separate from the generated IDs in SystemFontCatalog. */
enum BundledFont {
    SERIF("900001", "思源宋体 CN VF", "SourceHanSerifCN-VF.ttf.woff2");

    static final int MIN_WEIGHT = 250;
    static final int MAX_WEIGHT = 900;

    final String id;
    final String name;
    final String asset;

    BundledFont(String id, String name, String file) {
        this.id = id;
        this.name = name;
        this.asset = "reader_fonts/" + file;
    }

    static BundledFont find(String id) {
        for (BundledFont font : values()) {
            if (font.id.equals(id)) return font;
        }
        return null;
    }
}
