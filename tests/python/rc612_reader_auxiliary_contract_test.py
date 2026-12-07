"""Static contracts for RC6.1.2 restored reader features and backup compatibility."""
from pathlib import Path
root=Path(__file__).resolve().parents[2]
reader=(root/'tools/continuous_reader.js').read_text(encoding='utf-8')
html=(root/'tools/continuous_reader.html').read_text(encoding='utf-8')
menu=(root/'tools/mobile_menu.js').read_text(encoding='utf-8')
importer=(root/'app/src/main/java/org/calibreport/probe/EpubImporter.java').read_text(encoding='utf-8')
backup=(root/'app/src/main/java/org/calibreport/probe/BackupSettings.java').read_text(encoding='utf-8')
activity=(root/'app/src/main/java/org/calibreport/probe/MainActivity.java').read_text(encoding='utf-8')
assert 'data-epub-type' in importer and 'EPUB.equals(an)&&k.equals("type")' in importer
assert "case REFERENCE:if(!Arrays.asList(\"true\",\"false\").contains(value))throw invalid();return;" in backup
assert 'stopAtChapterEnd' in backup and 'shuheng.flow.reference.v1' in activity
assert 'maxlength="500"' in html and "query.length>500" in reader
assert 'search-prev' in reader and 'search-next' in reader and 'searchCurrentIndex' in reader
assert 'function applyReferenceMode(entry)' in reader and 'function jumpToReference(value)' in reader
assert 'function showFootnote(target' in reader and 'window.portFlowCloseFootnote=closeFootnote' in reader
assert 'navigation:openNavigationPanel,metadata:openBookMetadata' in reader
assert "padding-bottom:${Math.round(innerHeight*.35)}px!important" in reader
assert "speed.min='10';speed.max='120'" in menu
assert 'autoPrefs.stopAtChapterEnd' in reader
print('PASS RC6.1.2 source contracts: EPUB footnote semantics, reference-mode backup, 500-char search, result navigation, metadata/navigation, auto-scroll and chapter-end spacing')
