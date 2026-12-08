"""Static UI wiring guards; Android layout and touch require a device."""
from pathlib import Path
j=Path(__file__).resolve().parents[2]/'app/src/main/java/org/calibreport/probe'
s=(j/'MainActivity.java').read_text()
export=(j/'QuoteExportController.java').read_text().replace('pages.','');detail=(j/'QuoteDetailController.java').read_text().replace('pages.','');service=(j/'QuoteService.java').read_text()
assert 'new QuoteTemplateLibrary(ResearchDatabase.get(activity))' in export
assert 'quote-export-template-v1' not in (j/'ResearchDatabase.java').read_text() and 'readTemplates()' in (j/'ResearchDatabase.java').read_text()
assert 'lib.save(name,body,true)' in export
assert 'editor.addTextChangedListener' in export and 'QuoteExportFormats.renderTemplate(' in export
assert 'QuoteTemplate.FIELDS.toArray' in export and 'editor.getText().replace' in export
assert 'draft.format!=QuoteExportFormats.Format.CSV' in export and 'standard.setVisibility(active?View.GONE:View.VISIBLE)' in export
assert 'new QuoteExportFormats.Options(draft.format' in export and 'QuoteTemplate.compile(draft.template)' in export
assert 'source,sample,draft)' in export and '模板预览（示例数据）' in export
assert 'quotePage(ui,"引文详情",content,footer,null)' in detail and 'setMessage(details)' not in detail
assert 'content.addView(controls,new LinearLayout.LayoutParams(-1,-2))' in detail and 'content.addView(scroll,new LinearLayout.LayoutParams(-1,0,1))' in detail
assert 'ReadOnlySelection.install(passage,ui)' in detail and 'passage.setLineSpacing' in detail
assert 'context[0].quoteStart(continuous[0])' in detail and 'scroll.smoothScrollTo' in detail
assert 'new android.text.style.BackgroundColorSpan(ui.surface)' in detail and 'start+q.text.length()' in detail
assert 'QuoteReadingContext.saved(q)' in detail and 'service.get().readContext(q)' in detail and 'QuoteReadingContext.recover(q,quoteChapter(book,q.chapter,false).raw,1000)' in service
assert 'q.book.equals(book.key)' in service and 'if(!alive()||!dialog.isShowing())return' in detail
assert 'openSource.accept(q)' in detail and 'showQuoteExportMenu(Collections.singletonList(q)' in detail
assert 'original.withSource(service.get().resolveQuoteSource(original.book))' in detail
assert 'quoteStore().edit' not in detail and 'quoteStore().add' not in detail
assert '书衡 1.1.2' in s
print('PASS 18 template/detail integration guards (static)')
