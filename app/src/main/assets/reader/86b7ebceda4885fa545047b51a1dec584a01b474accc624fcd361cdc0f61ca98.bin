/* Stage 11.1: continuous reader for all supported reflowable formats. */
'use strict';
(() => {
const $=id=>document.getElementById(id), strip=$('strip');
const INITIAL_WINDOW=5, WINDOW=8, COMPACT_WINDOW=32, MAX_WINDOW_NODES=160000, MAX_CHAPTER=12*1024*1024, MAX_BATCH=12*1024*1024, MAX_HEIGHT=2000000, MAX_NODES=100000;
const tags=new Set('div span p h1 h2 h3 h4 h5 h6 a img br hr b i u s em strong small big sub sup blockquote pre code kbd samp var q cite abbr dfn del ins mark ruby rt rp rtc ul ol li dl dt dd table caption colgroup col thead tbody tfoot tr td th section article aside header footer nav main figure figcaption address wbr center font svg g path rect circle ellipse line polyline polygon image text tspan defs clipPath linearGradient radialGradient stop use symbol desc'.split(' '));
const svgTags=new Set('svg g path rect circle ellipse line polyline polygon image text tspan defs clipPath linearGradient radialGradient stop use symbol desc'.split(' '));
const attrs=new Set('id class style title lang dir alt width height align valign border cellpadding cellspacing colspan rowspan start value type role aria-label name data-epub-type viewBox preserveAspectRatio x y x1 x2 y1 y2 cx cy r rx ry d points fill stroke stroke-width transform opacity fill-opacity stroke-opacity offset stop-color stop-opacity clip-path font-size font-family text-anchor version'.split(' '));
const svgNS='http://www.w3.org/2000/svg';
const mathNS='http://www.w3.org/1998/Math/MathML';
const mathTags=new Set('math mrow mi mn mo mtext mspace ms mfrac msqrt mroot msub msup msubsup munder mover munderover mmultiscripts mprescripts none mtable mtr mtd mstyle merror mpadded mphantom menclose mfenced semantics'.split(' '));
const mathAttrs=new Set('display mathvariant mathsize mathcolor mathbackground scriptlevel displaystyle stretchy symmetric fence separator form lspace rspace minsize maxsize movablelimits accent accentunder linethickness numalign denomalign notation rowalign columnalign rowspacing columnspacing columnspan rowspan width height depth voffset open close separators'.split(' '));
function supportedNode(node){return !!node&&(node.m===1?mathTags.has(node.n):tags.has(node.n));}

const frameShell=`<!doctype html><html><head><meta charset="utf-8"><meta http-equiv="Content-Security-Policy" content="default-src 'none'; style-src 'self' 'unsafe-inline'; img-src 'self'; font-src 'self'; base-uri 'none'; form-action 'none'"></head><body></body></html>`;
let manifest,meta,spine,spinePositions=new Map(),groupForIndex=[],first=0,last=0,epoch=0,frames=[],busy=false,total=0,pending=false,blocked=new Map(),raf=0,lastY=0,direction=1, totalNodes=0, windowAbort=null;
const capacity=new Map();
const key=new URLSearchParams(location.search).get('book')||'';
const splitReference=new URLSearchParams(location.search).get('splitReference')==='1';
window.portSplitReading=splitReference;
const UI_ICONS={ pen:'<path d="m4 17 13-13 3 3L7 20H4zM14 7l3 3"/>',mark:'<path d="m5 15 9-11 6 5-9 11-6-5zm-2 7h13M5 15l-2 4 4 1"/>',note:'<path d="M5 3h14v18H5zM8 8h8m-8 4h8m-8 4h5"/>',copy:'<rect x="8" y="8" width="12" height="12" rx="2"/><path d="M16 8V6a2 2 0 0 0-2-2H6a2 2 0 0 0-2 2v8a2 2 0 0 0 2 2h2"/>',lookup:'<path d="M4 4h6a2 2 0 0 1 2 2v12a2 2 0 0 0-2-2H4zm8 2a2 2 0 0 1 2-2h6v8M16 14l4 4m0-2v4h-4"/>',search:'<circle cx="10.5" cy="10.5" r="6.5"/><path d="m16 16 5 5"/>',close:'<path d="m6 6 12 12M18 6 6 18"/>',export:'<path d="M12 3v12m-5-5 5 5 5-5M4 16v5h16v-5"/>',save:'<path d="m5 12 4 4L19 6"/>',locate:'<circle cx="12" cy="12" r="7"/><circle cx="12" cy="12" r="2"/><path d="M12 2v3m0 14v3M2 12h3m14 0h3"/>',edit:'<path d="m4 17 13-13 3 3L7 20H4zM14 7l3 3"/>',trash:'<path d="M4 6h16M9 6V3h6v3M6 6l1 15h10l1-15M10 10v7m4-7v7"/>',eraser:'<path d="m3 15 11-11 7 7-9 9H8zm7-7 8 8M12 20h9"/>',undo:'<path d="M9 5 3 11l6 6M3 11h11a6 6 0 0 1 6 6v3"/>',retry:'<path d="M20 10a8 8 0 1 0-2 8m2-14v6h-6"/>',stop:'<rect x="6" y="6" width="12" height="12" rx="1"/>',
};
let uiTipTimer=0;const uiTip=$('control-tip');
function hideControlTip(){clearTimeout(uiTipTimer);uiTip.hidden=true;}
function showControlTip(b){hideControlTip();uiTip.textContent=b.getAttribute('aria-label');uiTip.hidden=false;const r=b.getBoundingClientRect(),t=uiTip.getBoundingClientRect();uiTip.style.left=Math.max(8,Math.min(innerWidth-t.width-8,r.left+(r.width-t.width)/2))+'px';uiTip.style.top=(r.bottom+t.height+8<=innerHeight?r.bottom+5:Math.max(8,r.top-t.height-5))+'px';uiTipTimer=setTimeout(hideControlTip,1800);}
function bindControlTip(b){if(b.dataset.tipBound)return;b.dataset.tipBound='1';let timer=0,start=null,held=false;const stop=()=>{clearTimeout(timer);timer=0;start=null;};
 b.addEventListener('pointerdown',e=>{if(!e.isPrimary||e.button!==0||b.disabled)return;stop();hideControlTip();held=false;start={id:e.pointerId,x:e.clientX,y:e.clientY};timer=setTimeout(()=>{if(start&&b.isConnected&&!b.disabled){held=true;showControlTip(b);}},500);});
 b.addEventListener('pointermove',e=>{if(start&&e.pointerId===start.id&&Math.hypot(e.clientX-start.x,e.clientY-start.y)>8)stop();});
 for(const type of ['pointerup','pointercancel','pointerleave','lostpointercapture'])b.addEventListener(type,stop);
 b.addEventListener('contextmenu',e=>{e.preventDefault();});b.addEventListener('keydown',()=>{stop();held=false;});
 b.addEventListener('click',e=>{if(held&&e.detail!==0){held=false;e.preventDefault();e.stopImmediatePropagation();return;}held=false;hideControlTip();},true);
}
function iconControl(b,icon,label){b.type='button';b.classList.add('flow-icon');b.setAttribute('aria-label',label);b.innerHTML=`<svg aria-hidden="true" focusable="false" viewBox="0 0 24 24" width="21" height="21" fill="none" stroke="currentColor" stroke-width="1.65" stroke-linecap="round" stroke-linejoin="round">${UI_ICONS[icon]}</svg>`;bindControlTip(b);return b;}
const iconMap={'export-notes':'export','summary-save':'save','record-save':'save','record-cancel':'close','format-save':'save','search-run':'search','search-stop':'stop','auto-save':'save'};
for(const [id,icon] of Object.entries(iconMap)){const b=$(id);iconControl(b,icon,b.getAttribute('aria-label')||b.textContent.trim());}

window.addEventListener('resize',hideControlTip);window.addEventListener('pagehide',hideControlTip);
const chrome=$('reader-menu'), chromeContent=$('reader-menu-content'), mobile=window.PortMobileMenu;
const selectionTools=$('selection-tools');
const history=mobile.createHistory(p=>p&&JSON.stringify([p.chapter,p.offset,p.offset===null?Math.round(p.ratio*1000):null]));
let chromeTimer=0,settingsController=null,quickFormatOpen=false;
let tocRows=[];
window.portBook={key,title:'书衡'};

function toastChrome(text){
 if(!text)return;
 const el=$('menu-chrome');
 el.textContent=text;el.hidden=false;
 clearTimeout(chromeTimer);chromeTimer=setTimeout(()=>{el.hidden=true;},2200);
}
function parkSettings(){
 for(const id of ['format-panel','auto-panel']){
  const fields=$(id);
  fields.hidden=true;
  if(fields.parentElement!==$('settings-storage'))$('settings-storage').append(fields);
 }
}
function mainMenuOpen(){return !chrome.hidden&&chrome.classList.contains('flow-main-open');}
function setMenu(show){
 if(!show){
  if(chrome.hidden)return;
  parkSettings();
  chrome.hidden=true;chrome.classList.remove('flow-main-open');chromeContent.replaceChildren();
  resetStatsAnchor();
  settingsController=null;quickFormatOpen=false;
  hideControlTip();
  return;
 }
 // Finish the last scrolled interval before pausing the reading sampler.
 if(chrome.hidden&&statsGeneration>=0){
  const sample=collectStatsSnapshot(statsGeneration);
  if(sample.visible&&sample.text)statsBeforeMenu={generation:statsGeneration,sample,time:performance.now()};
 }
 resetStatsAnchor();
 dismissSelection();
 chrome.hidden=false;
 renderMainMenu();
}
function closeMenu(){
 if(!chrome.hidden){
  if(settingsController)settingsController.onclose();
  else if(!mainMenuOpen())renderMainMenu();
  else setMenu(false);
  return true;
 }
 if(!selected)return false;
 if(!$('color-palette').hidden){showSelectionColors(false);return true;}
 if(selectionPage){selectionPage=0;scheduleSelectionTools();return true;}
 dismissSelection();
 return true;
}
window.portFlowCloseMenu=closeMenu;
chrome.onclick=e=>{if(e.target===chrome||e.target===chromeContent)setMenu(false);};
chrome.addEventListener('wheel',e=>{if(e.target===chrome||e.target===chromeContent)e.preventDefault();},{passive:false});
function showMenuPanel(render){
 chrome.classList.remove('flow-main-open');
 parkSettings();settingsController=null;quickFormatOpen=false;
 chromeContent.replaceChildren();render(chromeContent);
}
function closeThen(fn){return ()=>{setMenu(false);fn();};}
function renderMainMenu(){
 const e=readingEntry();
 const r=e?.frame.getBoundingClientRect();
 const progress=r?(e.index+(paged()?pageNumber(e)/Math.max(1,pageCount(e)-1):Math.max(0,Math.min(1,-r.top/Math.max(1,r.height)))))/spine.length:0;
 showMenuPanel(container=>mobile.renderMain(container,{
  title:window.portBook.title,statsDefault:'本次阅读 0秒，0字，0单词',backLabel:splitReference?'关闭分屏':'返回书库',close:()=>setMenu(false),library:()=>leaveReader('/__library__'),
  orientation:()=>leaveReader(window.PortReaderPalette.nativeRoute('/__screen_direction__')),
  tabs:()=>leaveReader(window.PortReaderPalette.nativeRoute('/__reading_tabs__')),
  crossBack:new URLSearchParams(location.search).get('crossBack')==='1'?()=>leaveReader('/__cross_return__'):null,
  progress,ready:!!spine?.length,goto:openGoTo,jump:jumpProgress,
  canHistory:d=>history.can(d),history:d=>{history.record(positionNow(),true);setMenu(false);history.move(d,p=>locate(p,true));},
  actions:{
   toc:spine?.length?openToc:null,bookmarks:closeThen(openBookmarks),
   highlights:closeThen(openBookRecords),search:closeThen(openSearch),
   format:openQuickFormat,mode:openReadingMode,navigation:openNavigationPanel,metadata:openBookMetadata,
   lookup:closeThen(()=>nativeRoute('/__manage_lookup__')),settings:()=>openSettings(),
   ink:closeThen(startInk)
  }
 }));
 chrome.classList.add('flow-main-open');
}
function leaveReader(path){if(!saveSummary())return;savePosition();setMenu(false);nativeRoute(path);}
function jumpProgress(fraction){
 if(!spine?.length)return;
 const target=mobile.clamp(fraction)*spine.length,index=Math.min(spine.length-1,Math.floor(target));
 locate({chapter:spine[index],offset:null,quote:'',ratio:Math.min(1,target-index)});
}
function openGoTo(){
 showMenuPanel(container=>{
  const panel=mobile.panel(container,'跳转至指定位置',()=>setMenu(false));
  const form=document.createElement('form'),label=document.createElement('label'),input=document.createElement('input');
  label.textContent='阅读进度（%）';input.type='number';input.min='0';input.max='100';input.step='.1';input.required=true;
  label.append(input);form.append(label,mobile.button(null,'跳转',()=>form.requestSubmit()));
  form.className='goto-position';
  form.onsubmit=e=>{e.preventDefault();if(input.checkValidity())jumpProgress(input.valueAsNumber/100);};
  panel.append(form);input.focus({preventScroll:true});
 });
}
function navigateChapter(dir){
 const e=readingEntry();if(!e)return false;const target=neighborIndex(e.index,dir);if(target<0||target>=spine.length)return false;
 go(target).then(()=>recordStatus(dir>0?'已跳转至下一章':'已跳转至上一章')).catch(()=>recordStatus('章节跳转失败'));return true;
}
async function navigateBookEdge(end){
 if(!spine?.length)return false;const index=end?spine.length-1:0;
 try{await go(index);await new Promise(resolve=>requestAnimationFrame(()=>requestAnimationFrame(resolve)));const entry=chapterEntry(spine[index]);if(!entry)return false;
  if(paged())setPage(entry,end?pageCount(entry)-1:0);
  else window.scrollTo(0,end?Math.max(0,document.documentElement.scrollHeight-innerHeight):0);
  lastY=scrollY;refreshRunning();schedule();savePosition();recordStatus(end?'已到达全书末尾':'已返回全书开头');return true;
 }catch(_){recordStatus('全书跳转失败');return false;}
}
function openExtraNavigation(kind){
 const title=kind==='page_list'?'原书页码':'地标导航';
 const rows=(Array.isArray(manifest?.[kind])?manifest[kind]:[]).filter(r=>typeof r?.title==='string'&&spineContains(r.dest));
 showMenuPanel(container=>{
  const body=window.PortSecondary.mount(container,title,()=>openNavigationPanel(),'start');
  const query=document.createElement('input'),list=document.createElement('div'),count=document.createElement('div');query.type='search';query.placeholder='搜索'+title;query.setAttribute('aria-label','搜索'+title);query.className='reader-toc-query';list.className='toc-tree';body.append(query,count,list);
  let matches=[],next=0;function append(){const fragment=document.createDocumentFragment();for(const row of matches.slice(next,next+80)){const button=document.createElement('button');button.type='button';button.className='reader-chapter';button.textContent=row.title;button.style.display='block';button.style.width='100%';button.onclick=async()=>{const frag=typeof row.frag==='string'?row.frag:'';await go(spineIndex(row.dest),frag);const entry=chapterEntry(row.dest);if(frag&&entry&&!entry.frame.contentDocument.getElementById(frag))toastChrome('原书缺少该定位锚点，已跳至章节开头');};fragment.append(button);}list.append(fragment);next=Math.min(next+80,matches.length);}
  function render(){const q=query.value.trim().toLocaleLowerCase();matches=rows.filter(row=>row.title.toLocaleLowerCase().includes(q));list.replaceChildren();next=0;count.textContent=matches.length+' 项';append();body.scrollTop=0;}
  body.addEventListener('scroll',()=>{if(next<matches.length&&body.scrollHeight-body.scrollTop-body.clientHeight<240)append();},{passive:true});query.oninput=render;render();
 });
}
function openNavigationPanel(){
 showMenuPanel(container=>{
  const panel=mobile.panel(container,'章节导航',()=>setMenu(false));
  const e=readingEntry(),prev=e?neighborIndex(e.index,-1):-1,next=e?neighborIndex(e.index,1):spine?.length||0;
  const grid=document.createElement('div');grid.style.cssText='display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:8px;padding-top:10px;';
  const add=(icon,label,fn,enabled=true)=>{const b=mobile.button(icon,label,fn);b.style.cssText+='width:100%;background:var(--sh-reader-field,transparent);border:1px solid var(--sh-reader-line);';b.disabled=!enabled;if(!enabled)b.style.opacity='.4';grid.append(b);};
  add('prev','上一章',()=>{setMenu(false);navigateChapter(-1);},prev>=0);
  add('next','下一章',()=>{setMenu(false);navigateChapter(1);},next>=0&&next<spine.length);
  add('first','全书开头',()=>{setMenu(false);navigateBookEdge(false);},!!spine?.length);
  add('last','全书末尾',()=>{setMenu(false);navigateBookEdge(true);},!!spine?.length);
  if(manifest?.page_list?.length)add('next','原书页码',()=>openExtraNavigation('page_list'));
  if(manifest?.landmarks?.length)add('next','地标导航',()=>openExtraNavigation('landmarks'));
  panel.append(grid);
 });
}
function metadataText(value){if(value==null||value==='')return '';if(Array.isArray(value))return value.map(metadataText).filter(Boolean).join('、');if(typeof value==='object')return Object.entries(value).map(([k,v])=>k+'：'+metadataText(v)).join('；');return String(value);}
function openBookMetadata(){
 showMenuPanel(container=>{
  const panel=mobile.panel(container,'书籍信息',()=>setMenu(false));
  const rows=[['书名',meta?.title],['作者',meta?.authors||meta?.author],['出版社',meta?.publisher],['出版日期',meta?.publication_date||meta?.pubdate],['语言',meta?.languages||meta?.language],['丛书',meta?.series],['标签',meta?.tags],['简介',meta?.description||meta?.comments],['格式',manifest?.book_format],['阅读章节',spine?.length],['正文字符数',manifest?.sh_stats_chars],['正文词数',manifest?.sh_stats_words]];
  const list=document.createElement('div');list.style.cssText='display:grid;gap:0;padding-top:6px;';let count=0;
  for(const [label,raw] of rows){const value=metadataText(raw);if(!value)continue;const row=document.createElement('section'),name=document.createElement('strong'),text=document.createElement('div');row.style.cssText='padding:9px 2px;border-bottom:1px solid var(--sh-reader-line);overflow-wrap:anywhere;';name.textContent=label;text.textContent=value.slice(0,6000);text.style.cssText='white-space:pre-wrap;margin-top:3px;line-height:1.45;';row.append(name,text);list.append(row);count++;}
  if(!count){const empty=document.createElement('p');empty.textContent='原书没有提供可显示的书籍元数据。';list.append(empty);}panel.append(list);
 });
}
// Preserve the original navigation tree, including non-link volume/part headings.
const tocExpanded=new Set();
function spineIndex(name){return spinePositions.get(name)??-1;}
function spineContains(name){return spinePositions.has(name);}
function indexSpine(){spinePositions=new Map();for(let i=0;i<spine.length;i++)if(!spinePositions.has(spine[i]))spinePositions.set(spine[i],i);}
function buildToc(){
 const indices=new Map(spine.map((name,index)=>[name,index])),represented=new Set();
 tocRows=[];tocExpanded.clear();
 function walk(item,parent,depth){
  if(!item||typeof item!=='object'||depth>64||tocRows.length>=100000)return;
  const index=indices.get(item.dest),kids=Array.isArray(item.children)?item.children:[];
  if(index===undefined&&!kids.length)return;
  const row={id:tocRows.length,parent,depth,index,frag:typeof item.frag==='string'?item.frag:'',
   label:typeof item.title==='string'&&item.title.trim()?item.title.trim().slice(0,300):index!==undefined?(logicalGroup(index).title||`第 ${index+1} 节`):'章节',children:[]};
  tocRows.push(row);if(parent!==null)tocRows[parent].children.push(row.id);
  if(index!==undefined)represented.add(index);
  for(const child of kids)walk(child,row.id,depth+1);
 }
 // The manifest root is a synthetic container, not a real heading.
 for(const item of manifest.toc?.children||[])walk(item,null,0);
 const missing=spine.map((_,index)=>index).filter(i=>!represented.has(i));
 // Keep authored order; unlisted storage sections remain reachable separately.
 let parent=null;
 if(missing.length&&tocRows.length){parent=tocRows.length;tocRows.push({id:parent,parent:null,depth:0,index:undefined,frag:'',label:'其他正文',children:[]});}
 for(const index of missing){const group=logicalGroup(index),id=tocRows.length;tocRows.push({id,parent,index,depth:parent===null?0:1,label:group.start===index?group.title:group.title+'（'+(index-group.start+1)+'）',frag:'',children:[]});if(parent!==null)tocRows[parent].children.push(id);}
}
function currentTocRow(entry){
 if(!entry)return null;
 const doc=entry.frame.contentDocument,top=entry.frame.getBoundingClientRect().top;
 let best=null,bestY=-Infinity,previous=null;
 for(const row of tocRows){if(row.index===undefined)continue;
  if(row.index<entry.index&&(!previous||row.index>previous.index||row.index===previous.index&&row.depth>=previous.depth))previous=row;
  if(row.index!==entry.index)continue;
  const target=row.frag?doc.getElementById(row.frag):null;if(row.frag&&!target)continue;
  const y=top+(target?.getBoundingClientRect().top||0);
  if(y<=header()+12&&(y>bestY||y===bestY&&(!best||row.depth>=best.depth))){best=row;bestY=y;}
 }
 return best||previous||tocRows.find(row=>row.index===entry.index)||null;
}
function openToc(){
 showMenuPanel(container=>{
  const body=window.PortSecondary.mount(container,'目录',()=>setMenu(false),'start');
  const query=document.createElement('input'),list=document.createElement('div'),bar=document.createElement('div'),collapse=document.createElement('button'),currentButton=document.createElement('button');
  query.type='search';query.placeholder='搜索目录';query.setAttribute('aria-label','搜索目录');query.className='reader-toc-query';
  bar.className='toc-actions';collapse.type=currentButton.type='button';collapse.textContent='收起全部';currentButton.textContent='当前章节';bar.append(collapse,currentButton);list.className='toc-tree';body.append(query,bar,list);
  const current=currentTocRow(readingEntry());
  function reveal(){if(current)for(let p=current.parent;p!==null;p=tocRows[p].parent)tocExpanded.add(p);}
  function render(scrollCurrent=false){
   const term=query.value.trim().toLocaleLowerCase(),visible=new Set(),matching=new Set();
   if(term){for(const row of tocRows){if(row.label.toLocaleLowerCase().includes(term)){matching.add(row.id);for(let p=row.id;p!==null&&!visible.has(p);p=tocRows[p].parent)visible.add(p);}}
    // Matching a parent shows its descendants, too, preserving context.
    for(const row of tocRows)if(row.parent!==null&&matching.has(row.parent)){matching.add(row.id);visible.add(row.id);}}
   const fragment=document.createDocumentFragment(),shown=new Set();let selectedRow=null;
   for(const row of tocRows){
    if(term?!visible.has(row.id):row.parent!==null&&(!shown.has(row.parent)||!tocExpanded.has(row.parent)))continue;
    shown.add(row.id);const wrapper=document.createElement('div');wrapper.className='toc-node';wrapper.dataset.tocId=String(row.id);wrapper.style.paddingInlineStart=(Math.min(row.depth,6)*8)+'px';
    if(row.children.length){const toggle=document.createElement('button');toggle.type='button';toggle.className='toc-toggle';const expanded=!!term||tocExpanded.has(row.id);toggle.textContent=expanded?'▾':'▸';toggle.setAttribute('aria-label',(expanded?'收起':'展开')+row.label);toggle.setAttribute('aria-expanded',String(expanded));toggle.disabled=!!term;toggle.onclick=()=>{if(!tocExpanded.delete(row.id))tocExpanded.add(row.id);render();};wrapper.append(toggle);}else{const spacer=document.createElement('span');spacer.className='toc-spacer';wrapper.append(spacer);}
    const button=document.createElement('button');button.type='button';button.className='reader-chapter';button.textContent=row.label;if(row.children.length)button.classList.add('toc-parent');
    if(row===current){button.setAttribute('aria-current','true');selectedRow=wrapper;}
    button.onclick=()=>{if(row.index!==undefined)go(row.index,row.frag);else if(!term){if(!tocExpanded.delete(row.id))tocExpanded.add(row.id);render();}};
    wrapper.append(button);fragment.append(wrapper);
   }
   const oldTop=body.scrollTop;list.replaceChildren(fragment);body.scrollTop=scrollCurrent&&selectedRow?oldTop+selectedRow.getBoundingClientRect().top-body.getBoundingClientRect().top:oldTop;
  }
  reveal();render(true);
  query.oninput=()=>{render();body.scrollTop=0;};collapse.onclick=()=>{query.value='';tocExpanded.clear();render();body.scrollTop=0;};currentButton.onclick=()=>{query.value='';reveal();render(true);};currentButton.disabled=!current;
 });
}
function applyQuickSettings(changes){
 const next={...appearance};
 if(owns(changes,'base_font_size'))next.size=changes.base_font_size;
 if(owns(changes,'current_color_scheme'))next.theme=changes.current_color_scheme;
 if(owns(changes,'margin_left')){next.left=changes.margin_left;next.right=changes.margin_right;}
 if(changes.shuheng_quick_format){
  next.font=changes.shuheng_quick_format.direct||'@original';
  next.line=changes.shuheng_quick_format.spacing||0;
 }
 if(!persistAppearance(validatedAppearance(next))){toastChrome('保存失败，设置未改变');openQuickFormat();return;}
 refreshAppearance();
}
function openQuickFormat(){
 showMenuPanel(container=>{
  const firstText=readingEntry()?.frame.contentDocument.body;
  const originalSize=firstText?Math.round(parseFloat(getComputedStyle(firstText).fontSize))||16:16;
  const a=appearance;
  mobile.renderFormat(container,{
   close:()=>setMenu(false),size:a.size,originalSize,quick:{direct:a.font,spacing:a.line||null},
   catalog:window.portSystemFonts,left:a.left,right:a.right,theme:a.theme,
   scopeLabel:appearanceScope()==='book'?'仅本书':'全局默认',settings:()=>openSettings(),change:applyQuickSettings
  });
  quickFormatOpen=true;
 });
 loadFontCatalog();
}
function openReadingMode(){
 showMenuPanel(container=>mobile.renderMode(container,{
  close:()=>setMenu(false),flow:mode!=='paged',auto:!!auto,speed:autoPrefs.speed,setSpeed:setAutoSpeed,
  actions:[
   [(mode==='paged'?'● ':'○ ')+(readingEntry()?.frame.contentDocument.documentElement.dataset.flowVertical==='1'?'左右分页（原书竖排）':'左右分页'),()=>{changeCrossMode('paged');openReadingMode();}],
   [(mode==='continuous'?'● ':'○ ')+'连续跨章'+(readingEntry()?.frame.contentDocument.documentElement.dataset.flowVertical==='1'?'（横排）':''),()=>{changeCrossMode('continuous');openReadingMode();}],
   [(mode==='confirm'?'● ':'○ ')+'确认跨章'+(readingEntry()?.frame.contentDocument.documentElement.dataset.flowVertical==='1'?'（横排）':''),()=>{changeCrossMode('confirm');openReadingMode();}],
   [(referenceMode?'关闭':'开启')+'参考模式',()=>{toggleReferenceMode();openReadingMode();}],
   ...(referenceMode?[['按段落编号跳转',openReferenceJump]]:[]),
   ...(mode==='paged'?[]:[[(auto?'停止':'开始')+'自动滚动',closeThen(()=>auto?stopAuto():startAuto())]]),
   ['滚动行为',()=>openSettings('滚动行为')]
  ]
 }));
}
function mountFormatFields(body,page){
 const form=$('format-panel');
 for(const part of form.querySelectorAll('[data-settings-page]'))part.hidden=part.dataset.settingsPage!==page;
 $('format-save').hidden=page==='reset';$('format-reset').hidden=page!=='reset';
 collectFonts();
 $('format-scope').value=appearanceScope();
 $('format-scope').querySelector('[value=book]').disabled=!BOOK_APPEAR;
 fillFormat();$('format-status').textContent='';
 form.hidden=false;body.append(form);loadFontCatalog();
}
function mountAutoFields(body){
 $('auto-speed').value=autoPrefs.speed;$('auto-pause').value=autoPrefs.pause;$('auto-stop-chapter').checked=autoPrefs.stopAtChapterEnd===true;
 $('auto-status').textContent='';$('cross-mode').value=mode;
 $('auto-panel').hidden=false;body.append($('auto-panel'));
}
// Selection controls are global UI preferences, independent of book appearance.
const SELECTION_STYLE_KEY='shuheng.reader.selectionStyle';
function readSelectionStyle(){
 let raw;try{raw=JSON.parse(localStorage.getItem(SELECTION_STYLE_KEY)||'null');}catch(_){}
 return window.PortAdvancedSettings.selectionStyle(raw);
}
function toolbarBackground(style){
 const rgb=themeVars().paper.slice(1).match(/../g).map(v=>parseInt(v,16));
 return `rgba(${rgb.join(',')},${style.bar/100})`;
}
function mountSelectionFields(body){
 const make=(tag,text,cls)=>{const e=document.createElement(tag);if(text!=null)e.textContent=text;if(cls)e.className=cls;return e;};
 const panel=make('section',null,'sh-selection-settings');
 const preview=make('div',null,'sh-selection-preview');preview.setAttribute('aria-hidden','true');
 const backdrop=make('div','阅读文字 Reader text Чтение','sh-selection-preview-text');
 const bar=make('div',null,'sh-selection-preview-bar');
 for(const id of ['copy-selection','lookup-selection','add-highlight','collect-quote']){const cell=make('span');cell.append($(id).querySelector('svg').cloneNode(true));bar.append(cell);}
 const line=make('div','选中文字','sh-selection-preview-range');
 const h=make('span',null,'sh-selection-preview-handle');h.append($('flow-handle-end').querySelector('svg').cloneNode(true));line.append(h);
 preview.append(backdrop,bar,line);panel.append(preview);
 const fields={},values={};
 for(const [key,title,min,max,suffix] of [['bar','工具栏背景不透明度',40,100,'%'],['handle','选择柄不透明度',30,100,'%'],['size','图标尺寸',18,28,' px']]){
  const label=make('label',null,'sh-field'),row=make('div',null,'sh-range'),input=make('input'),output=make('output');
  input.type='range';input.min=min;input.max=max;input.step=1;input.setAttribute('aria-label',title);input.id='selection-setting-'+key;output.setAttribute("for",input.id);
  fields[key]=input;values[key]={output,suffix};row.append(input,output);label.append(make('span',title),row);panel.append(label);input.addEventListener('input',draw);
 }
 function draft(){return window.PortAdvancedSettings.selectionStyle(Object.fromEntries(Object.entries(fields).map(([k,v])=>[k,Number(v.value)])));}
 function draw(){const style=draft();bar.style.background=toolbarBackground(style);bar.style.setProperty('--selection-icon-size',style.size+'px');h.style.opacity=String(style.handle/100);for(const [k,{output,suffix}] of Object.entries(values))output.textContent=style[k]+suffix;}
 function fill(style){for(const k of Object.keys(fields))fields[k].value=String(style[k]);draw();}
 const actions=make('div',null,'sh-actions'),status=make('div',null,'sh-error');status.setAttribute('role','status');
 const button=(text,fn)=>{const b=make('button',text);b.type='button';b.onclick=fn;return b;};
 actions.append(button('恢复默认',()=>{fill(window.PortAdvancedSettings.selectionStyle());status.textContent='';}),button('取消',()=>openSettings()),button('保存',()=>{try{localStorage.setItem(SELECTION_STYLE_KEY,JSON.stringify(draft()));updateSelectionStyle();openSettings();}catch(_){status.textContent='保存失败，原设置未改变';}}));
 panel.append(actions,status);body.append(panel);fill(readSelectionStyle());
}
function openSettings(initialPage){
 stopAuto();
 const page=(name,id)=>[name,body=>mountFormatFields(body,id)];
 showMenuPanel(container=>{
  settingsController=window.PortAdvancedSettings.mount(container,{
   close:()=>setMenu(false),backHome:renderMainMenu,leavePage:parkSettings,initialPage,
   groups:[
    ['外观与排版',[page('高级字体设置','fonts'),page('段落与页面布局','layout'),page('页眉与页脚','running'),page('自定义 CSS','css')]],
    ['阅读与交互',[
     ['滚动行为',mountAutoFields],
     ['文字选择',mountSelectionFields],
     ['屏幕方向',()=>leaveReader(window.PortReaderPalette.nativeRoute('/__screen_direction__')),true],
     ['查询源管理',()=>leaveReader('/__manage_lookup__'),true]
    ]],
    ['配色管理',[['应用与全局阅读配色',()=>leaveReader('/__color_management__'),true],page('配色方案','colors'),['自定义配色管理',body=>mountPresets(body,'palettes')]]],
    ['配置管理',[['阅读配置方案',body=>mountPresets(body,'profiles')],page('恢复默认排版','reset')]]
   ]
  });
 });
}
const PRESETS_KEY='shuheng.reader.presets.v1';
function readPresets(){try{const o=JSON.parse(localStorage.getItem(PRESETS_KEY)||'{}');const out={profiles:[],palettes:[]};for(const kind of Object.keys(out)){if(!Array.isArray(o[kind]))continue;const seen=new Set();for(const row of o[kind].slice(0,40)){if(!row||typeof row.name!=='string'||!row.name.trim()||row.name.length>60||seen.has(row.name))continue;if(kind==='palettes'&&!validColors(row.value)||kind==='profiles'&&(!row.value||typeof row.value!=='object'||Array.isArray(row.value)))continue;seen.add(row.name);out[kind].push({name:row.name,value:kind==='profiles'?validatedAppearance(row.value):row.value.slice()});}}return out;}catch(_){return {profiles:[],palettes:[]};}}
function mountPresets(body,kind){
 const palette=kind==='palettes';let catalog=readPresets(),selected=null;
 const make=(tag,text)=>{const e=document.createElement(tag);if(text)e.textContent=text;return e;};
 const wrap=make('div');wrap.className='sh-preset-editor';body.append(wrap);
 const scope=make('select');for(const [value,label] of [['global','全局默认'],['book','仅本书']]){const o=make('option',label);o.value=value;o.disabled=value==='book'&&!BOOK_APPEAR;scope.append(o);}scope.value=appearanceScope();
 const scopeLabel=make('label','应用范围');scopeLabel.append(scope);wrap.append(scopeLabel);
 const list=make('div');list.className='sh-preset-list';wrap.append(list);
 const name=make('input');name.type='text';name.maxLength=60;name.placeholder='方案名称';name.setAttribute('aria-label','方案名称');wrap.append(name);
 const colors=[];if(palette){for(const [i,label] of ['背景色','文字色','强调色'].entries()){const l=make('label',label),c=make('input');c.type='color';c.value=appearanceColors(appearance)[i];l.append(c);wrap.append(l);colors.push(c);}}
 const status=make('div');status.className='sh-error';status.setAttribute('role','status');
 function commit(rows){const fresh=readPresets();if(JSON.stringify(fresh[kind])!==JSON.stringify(catalog[kind])){catalog=fresh;selected=null;render();status.textContent='方案已在另一阅读器修改，请重新选择';return false;}fresh[kind]=rows;try{localStorage.setItem(PRESETS_KEY,JSON.stringify(fresh));catalog=fresh;status.textContent='';render();return true;}catch(_){status.textContent='方案保存失败';return false;}}
 function render(){list.replaceChildren();for(const row of catalog[kind]){const b=make('button',row.name);b.type='button';b.setAttribute('aria-pressed',String(row.name===selected));b.onclick=()=>{selected=row.name;name.value=row.name;if(palette)colors.forEach((c,i)=>c.value=row.value[i]);render();};list.append(b);}if(!catalog[kind].length)list.append(make('p','尚无已保存方案'));}
 function current(){return scope.value==='book'?(bookAppearance||globalAppearance):globalAppearance;}
 function save(update){const n=name.value.trim(),rows=catalog[kind].slice(),index=rows.findIndex(x=>x.name===selected);if(!n||n.length>60||/[\x00-\x1f\x7f]/.test(n)){status.textContent='请输入有效的方案名称';return;}if(update&&index<0){status.textContent='请先选择方案';return;}if(rows.some((x,i)=>x.name===n&&(!update||i!==index))){status.textContent='方案名称已存在';return;}if(!update&&rows.length>=40){status.textContent='最多保存 40 套方案';return;}const value=palette?colors.map(c=>c.value):validatedAppearance(current());if(palette&&!validColors(value)){status.textContent='正文对比度至少 4.5:1，强调色至少 3:1';return;}const row={name:n,value};if(update)rows[index]=row;else rows.push(row);if(commit(rows)){selected=n;render();}}
 const actions=make('div');actions.className='sh-preset-actions';wrap.append(actions,status);
 const action=(label,fn)=>{const b=make('button',label);b.type='button';b.onclick=fn;actions.append(b);};
 action('另存当前方案',()=>save(false));action('更新所选方案',()=>save(true));
 action('重命名',()=>{const n=name.value.trim(),rows=catalog[kind].slice(),i=rows.findIndex(x=>x.name===selected);if(i<0||!n||n.length>60||/[\x00-\x1f\x7f]/.test(n)||rows.some((x,j)=>j!==i&&x.name===n)){status.textContent='请选择方案并输入不重复的名称';return;}rows[i]={...rows[i],name:n};if(commit(rows)){selected=n;render();}});
 action('删除',()=>{if(!catalog[kind].some(x=>x.name===selected))return;if(commit(catalog[kind].filter(x=>x.name!==selected))){selected=null;name.value='';render();}});
 action('应用方案',()=>{const row=catalog[kind].find(x=>x.name===selected);if(!row){status.textContent='请先选择方案';return;}const next=palette?validatedAppearance({...current(),theme:'shuheng-custom',customColors:row.value}):validatedAppearance(row.value);if(!persistAppearance(next,scope.value)){status.textContent='应用失败，原设置未改变';return;}refreshAppearance();openSettings();});
 render();
}
function mountSecondaryPanel(id,title,close,titleId,closeId){
 const panel=$(id),contents=[...panel.childNodes].filter(node=>node.id!==titleId&&node.id!==closeId&&(titleId||node.localName!=='strong'));
 panel.replaceChildren();panel.classList.add('reader-secondary');
 const body=window.PortSecondary.mount(panel,title,close);
 body.append(...contents);
 if(titleId)panel.querySelector('h2').id=titleId;
 panel.querySelector('.sh-sec-head button').id=closeId;
 return body;
}
function bindMenuTap(doc,entry=null){let down=null,armed=null;doc.addEventListener('pointerdown',ev=>{armed=null;down=ev.isPrimary&&ev.button===0?{id:ev.pointerId,x:ev.clientX,y:ev.clientY,t:performance.now()}:null;},{passive:true});doc.addEventListener('pointercancel',()=>{down=null;armed=null;},{passive:true});doc.addEventListener('pointerup',ev=>{const d=down;down=null;armed=null;if(!d||d.id!==ev.pointerId||performance.now()-d.t>350||Math.hypot(ev.clientX-d.x,ev.clientY-d.y)>12)return;armed={x:ev.clientX,y:ev.clientY,t:performance.now()};},{passive:true});doc.addEventListener('click',ev=>{const a=armed;armed=null;if(!a||performance.now()-a.t>600||Math.hypot(ev.clientX-a.x,ev.clientY-a.y)>12||busy||modalOpen()||overlay||inkSession||ev.target.closest?.('a,button,input,select,textarea,[data-flow-review],header,footer')||(doc===document&&ev.target.closest?.('#reader-menu,#selection-tools,#flow-selection-layer,.reader-secondary')))return;const sel=doc.getSelection();if(sel&&!sel.isCollapsed)return;const y=ev.clientY+(entry?entry.frame.getBoundingClientRect().top:0);if(y<0||y>Math.min(120,innerHeight*.2))return;setMenu(chrome.hidden);},{passive:true});}
bindMenuTap(document);
const APPEAR='shuheng.flow.appearance.v1', PALETTES={
 'shuheng-paper':['#f5f0e6','#302c27','#315946'], 'shuheng-white':['#ffffff','#292929','#255b91'],
 'shuheng-green':['#dce7d9','#344438','#345d4b'], 'shuheng-night':['#242424','#d1d1d1','#90bddf']};
const appColors=new URLSearchParams(location.search).get('appColors')?.split(',');
PALETTES['shuheng-app']=validColors(appColors)?appColors:PALETTES['shuheng-paper'];
const BAR_FIELDS=["headerLeft", "headerCenter", "headerRight", "footerLeft", "footerCenter", "footerRight"], BAR_VALUES=["none", "title", "author", "series", "chapter", "topChapter", "clock", "progress", "chapterProgress", "page", "chapterPage", "remaining", "chapterRemaining"];
const DEFAULT_FONT='思源宋体 CN VF', RETIRED_FONT='思源黑体 CN VF';
const DEFAULT_APPEAR={portraitColumns:0,landscapeColumns:0,maxWidth:0,maxHeight:0,coverRatio:"preserve",headerLeft:"none",headerCenter:"none",headerRight:"none",footerLeft:"none",footerCenter:"none",footerRight:"none",theme:'shuheng-app',customColors:null,override:'smart',size:0,font:DEFAULT_FONT,line:0,para:-1,left:18,right:18,top:12,bottom:12,color:'yellow',standard:'serif',serif:'',sans:'',mono:'',han:'',west:'',userCSS:''};
const COLORS={yellow:['#e8d784','#62551c','黄色'],green:['#a6d3a4','#315c35','绿色'],blue:['#a8cde8','#304c69','蓝色'],red:['#efb2bb','#733d48','粉色'],purple:['#d9bde9','#5d426f','紫色']};
function validColors(a){return Array.isArray(a)&&a.length===3&&a.every(c=>typeof c==='string'&&/^#[0-9a-f]{6}$/i.test(c))&&contrast(a[0],a[1])>=4.5&&contrast(a[0],a[2])>=3;}
function contrast(a,b){const lum=c=>c.slice(1).match(/../g).map(v=>parseInt(v,16)/255).map(v=>v<=.04045?v/12.92:((v+.055)/1.055)**2.4).reduce((n,v,i)=>n+v*[.2126,.7152,.0722][i],0);const x=lum(a),y=lum(b);return (Math.max(x,y)+.05)/(Math.min(x,y)+.05);}
function appearanceColors(a){return a.theme==='shuheng-custom'&&validColors(a.customColors)?a.customColors:PALETTES[a.theme]||PALETTES['shuheng-app'];}
function isDark(a=appearance){return appearanceColors(a)[0].slice(1).match(/../g).map(v=>parseInt(v,16)/255).map(v=>v<=.04045?v/12.92:((v+.055)/1.055)**2.4).reduce((n,v,i)=>n+v*[.2126,.7152,.0722][i],0)<.18;}
const owns=(o,k)=>typeof k==='string'&&Object.prototype.hasOwnProperty.call(o,k);
const validFont=n=>typeof n==='string'&&n.length>0&&n.length<=160&&!/[\x00-\x1f\x7f]/.test(n)&&(!n.startsWith('@')||['@original','@system','@advanced'].includes(n));
const FONT_GENERIC={serif:'serif',sans:'sans-serif',mono:'monospace'};
const fontMapping=n=>validFont(n)&&!n.startsWith('@')?n:'';
// A deliberately limited stylesheet grammar. No at-rules, resource loads, generated text,
// visibility, positioning, pseudo selectors or layout-container overrides. Validate every
// declaration rather than silently accepting a partially parsed rule.
const USER_PROPS=new Set('font-family font-size font-weight font-style font-variant font-variant-caps line-height letter-spacing word-spacing text-align text-indent text-decoration text-decoration-line text-decoration-style text-decoration-color color background-color border-color margin-top margin-bottom padding-top padding-bottom white-space overflow-wrap word-break'.split(' '));
const USER_LENGTHS=new Set('font-size line-height letter-spacing word-spacing text-indent margin-top margin-bottom padding-top padding-bottom'.split(' '));
const USER_COLORS=new Set(['color','background-color','border-color','text-decoration-color']);
function compileUserCSS(raw,forceColors=false){
 if(typeof raw!=='string'||raw.length>12000)throw Error('CSS 最多 12000 个字符');
 if(!raw.trim())return '';
 const input=raw.replace(/\/\*[\s\S]*?\*\//g,'').trim();
 if(/[@\\<]|\/\*|\*\//.test(input))throw Error('不支持 @ 规则、转义或 HTML');
 let rest=input,rules=0,out='';const probe=document.createElement('span').style;
 while(rest){const m=/^([^{}]+)\{([^{}]*)\}/.exec(rest);if(!m||++rules>80)throw Error('CSS 规则格式错误或超过 80 条');rest=rest.slice(m[0].length).trim();
  const selectors=m[1].trim().split(',').map(x=>x.trim());if(selectors.length>16||selectors.some(x=>!x||x.length>180||!/^[\p{L}\p{N}_.*# >+~\-]+$/u.test(x)||/(^|[ >+~])(?:html|head)(?=$|[.# >+~])/i.test(x)))throw Error('仅支持正文标签、类、ID 和组合选择器');
  const scoped=selectors.map(x=>/^body(?:$|[.# >+~])/i.test(x)?x:'body '+x);try{document.querySelector(scoped.join(','));}catch(_){throw Error('CSS 选择器无效');}
  let decls=[];for(const part of m[2].split(';')){if(!part.trim())continue;const d=/^\s*([a-z-]+)\s*:\s*(.*?)\s*$/is.exec(part);if(!d)throw Error('CSS 声明格式错误');const prop=d[1].toLowerCase(),value=d[2].replace(/\s*!important\s*$/i,'').trim();
   if(!USER_PROPS.has(prop)||!value||value.length>240||/\b(?:url|var|env|attr|image|image-set|paint|expression|calc|min|max|clamp)\s*\(/i.test(value)||!/^[\p{L}\p{N}\s#.,%()+\-_'"/]+$/u.test(value))throw Error('不支持的 CSS 属性或值：'+prop);
   probe.cssText='';probe.setProperty(prop,value);const normalized=probe.getPropertyValue(prop);if(!normalized)throw Error('CSS 值无效：'+prop);
   // Only bounded simple lengths and ordinary keywords; no exponential notation,
   // nested calculations, viewport-relative sizes or unrestricted unitless line height.
   if(USER_LENGTHS.has(prop)&&!['normal','inherit','initial','unset','small','medium','large','smaller','larger','x-small','xx-small','x-large','xx-large','xxx-large','auto'].includes(value.toLowerCase())){const n=/^(-?\d+(?:\.\d+)?|-?\.\d+)(px|pt|em|rem|%)?$/i.exec(value);if(!n)throw Error('仅支持简单 CSS 尺寸：'+prop);const v=Math.abs(Number(n[1])),unit=(n[2]||'').toLowerCase();if(v>(unit==='px'||unit==='pt'?256:unit==='%'?300:unit==='em'||unit==='rem'?12:prop==='line-height'?4:0))throw Error('CSS 尺寸超出安全范围：'+prop);}
   if(!(forceColors&&USER_COLORS.has(prop)))decls.push(prop+':'+normalized+'!important;');
  }if(decls.length)out+=scoped.join(',')+'{'+decls.join('')+'}\n';
 }return out;
}
function cleanUserCSS(s){try{compileUserCSS(s);return s;}catch(_){return '';}}
function validatedAppearance(o){o=o&&typeof o==='object'?o:{};const bounded=(k,min,max,otherwise)=>typeof o[k]==='number'&&Number.isFinite(o[k])&&o[k]>=min&&o[k]<=max?o[k]:otherwise;return {portraitColumns:Math.round(bounded("portraitColumns",0,4,0)),landscapeColumns:Math.round(bounded("landscapeColumns",0,4,0)),maxWidth:bounded("maxWidth",0,2400,0),maxHeight:bounded("maxHeight",0,2400,0),coverRatio:o.coverRatio==="original"?"original":"preserve",...Object.fromEntries(BAR_FIELDS.map(k=>[k,BAR_VALUES.includes(o[k])?o[k]:"none"])),theme:o.theme==='shuheng-custom'&&validColors(o.customColors)?o.theme:owns(PALETTES,o.theme)?o.theme:DEFAULT_APPEAR.theme,customColors:validColors(o.customColors)?o.customColors.slice():null,override:['never','dark','always','smart'].includes(o.override)?o.override:'smart',size:o.size===0?0:bounded('size',8,64,0),font:validFont(o.font)?o.font:DEFAULT_FONT,line:o.line===0?0:bounded('line',1,2.4,0),para:o.para===-1?-1:bounded('para',0,2,-1),left:bounded('left',0,128,18),right:bounded('right',0,128,18),top:bounded('top',0,128,12),bottom:bounded('bottom',0,128,12),color:owns(COLORS,o.color)?o.color:'yellow',standard:owns(FONT_GENERIC,o.standard)?o.standard:'serif',serif:fontMapping(o.serif),sans:fontMapping(o.sans),mono:fontMapping(o.mono),han:fontMapping(o.han),west:fontMapping(o.west),userCSS:cleanUserCSS(o.userCSS)};}
function readGlobalAppearance(){try{const raw=localStorage.getItem(APPEAR);if(raw)return validatedAppearance(JSON.parse(raw));const p=JSON.parse(localStorage.getItem('calibre-port-stage1.1-settings')||'{}').prefs||{},q=p.shuheng_quick_format||{},f=p.standalone_font_settings||{};return validatedAppearance({theme:p.current_color_scheme,override:p.override_book_colors,size:p.base_font_size,font:q.direct,line:q.spacing,para:p.shuheng_paragraph_spacing,left:p.margin_left,right:p.margin_right,top:p.margin_top,bottom:p.margin_bottom,standard:f.standard_font,serif:f.serif_family,sans:f.sans_family,mono:f.mono_family,userCSS:p.user_stylesheet});}catch(_){return {...DEFAULT_APPEAR};}}
const BOOK_APPEAR=/^[a-f0-9]{64}$/.test(key)?APPEAR+'.'+key:null;
function readBookAppearance(){if(!BOOK_APPEAR)return null;try{const raw=localStorage.getItem(BOOK_APPEAR);if(raw){const o=JSON.parse(raw);if(o&&typeof o==='object'&&!Array.isArray(o))return validatedAppearance(o);}}catch(_){}return null;}
let globalAppearance=readGlobalAppearance(),bookAppearance=readBookAppearance(),appearance=bookAppearance||globalAppearance,fontRows=new Map(),fontLoading=false,fontCatalogLoaded=false;
function appearanceScope(){return bookAppearance||(window.portSplitReading&&BOOK_APPEAR)?'book':'global';}
function scopeDraft(){return $('format-scope').value==='book'?(bookAppearance||globalAppearance):globalAppearance;}
function scopeStatus(){const local=$('format-scope').value==='book';$('format-scope-info').textContent=local?(bookAppearance?'本书使用独立排版':'保存后，本书将使用独立排版'):(bookAppearance?'本书不受全局更改影响':'未独立设置的书籍跟随全局');$('format-inherit').hidden=!bookAppearance;}
function inheritAppearance(){if(!BOOK_APPEAR||!bookAppearance)return true;try{localStorage.removeItem(BOOK_APPEAR);if(localStorage.getItem(BOOK_APPEAR)!==null)return false;}catch(_){return false;}bookAppearance=null;appearance=globalAppearance;return true;}
function collectFonts(){
 fontRows=mobile.cleanCatalog(window.portSystemFonts,name=>validFont(name)&&!name.startsWith('@'));
 if(!fontRows.has(DEFAULT_FONT))fontRows.set(DEFAULT_FONT,[{id:'900001',weight:250,maxWeight:900,italic:false}]);
}
function themeVars(){const [bg,fg,link]=appearanceColors(appearance);const mix=f=>{const a=bg.slice(1).match(/../g).map(x=>parseInt(x,16)),b=fg.slice(1).match(/../g).map(x=>parseInt(x,16));return '#'+a.map((n,i)=>Math.round(n+(b[i]-n)*f).toString(16).padStart(2,'0')).join('');};return {paper:bg,ink:fg,link,muted:mix(.74),line:mix(.28),surface:mix(.12),highlight:COLORS[appearance.color][isDark()?1:0]};}
function applyTheme(root){if(root===document.documentElement){const v=themeVars();window.PortReaderPalette.apply({background:v.paper,foreground:v.ink,link:v.link});}for(const [k,v] of Object.entries(themeVars()))root.style.setProperty('--'+k,v);root.style.colorScheme=isDark()?'dark':'light';}
// Render-only color adaptation. Keep author inline declarations intact across theme
// changes, including !important and shorthands. Read computed styles before writes.
const colorOriginals=new WeakMap();
function clearColorAdaptation(doc){const saved=colorOriginals.get(doc);if(saved)for(const [el,attr] of saved){if(attr===null)el.removeAttribute('style');else el.setAttribute('style',attr);}colorOriginals.delete(doc);}
function colorWrite(doc,el,prop,value){let saved=colorOriginals.get(doc);if(!saved){saved=new Map();colorOriginals.set(doc,saved);}if(!saved.has(el))saved.set(el,el.getAttribute('style'));el.style.setProperty(prop,value,'important');}
const rgbText=c=>`rgb(${c.slice(0,3).map(v=>Math.max(0,Math.min(255,Math.round(v)))).join(', ')})`;
function colorRGBA(s){if(typeof s!=='string')return null;if(s==='transparent')return [0,0,0,0];if(/^#[0-9a-f]{6}$/i.test(s))return [...s.slice(1).match(/../g).map(x=>parseInt(x,16)),1];const m=/^rgba?\(\s*([\d.]+)[,\s]+([\d.]+)[,\s]+([\d.]+)(?:\s*[,/]\s*([\d.]+))?\s*\)$/i.exec(s);if(!m)return null;const c=[+m[1],+m[2],+m[3],m[4]===undefined?1:+m[4]];return c.every(Number.isFinite)&&c.slice(0,3).every(v=>v>=0&&v<=255)&&c[3]>=0&&c[3]<=1?c:null;}
const blendRGB=(a,b,f)=>a.slice(0,3).map((v,i)=>v+(b[i]-v)*f);
const composite=(fg,bg)=>blendRGB(bg,fg,fg[3]);
const luminance=c=>c.slice(0,3).map(v=>{v=v/255;return v<=.04045?v/12.92:((v+.055)/1.055)**2.4;}).reduce((n,v,i)=>n+v*[.2126,.7152,.0722][i],0);
function colorContrast(a,b){const x=luminance(a),y=luminance(b);return (Math.max(x,y)+.05)/(Math.min(x,y)+.05);}
// Mix toward the nearer neutral endpoint only as far as necessary. Test the
// rounded 8-bit result, not just the floating-point candidate.
function readableRGB(fg,bg,target){const actual=composite(fg,bg);if(colorContrast(actual,bg)>=target)return null;let best=null;for(const end of [[0,0,0],[255,255,255]]){if(colorContrast(end,bg)<target)continue;let lo=0,hi=1;for(let i=0;i<12;i++){const mid=(lo+hi)/2;if(colorContrast(blendRGB(actual,end,mid),bg)>=target)hi=mid;else lo=mid;}let c=blendRGB(actual,end,hi).map(Math.round);if(colorContrast(c,bg)<target)c=blendRGB(actual,end,Math.min(1,hi+.008)).map(Math.round);if(colorContrast(c,bg)<target)c=end;const dist=c.reduce((n,v,i)=>n+(v-actual[i])**2,0);if(!best||dist<best.dist)best={c,dist};}return best?.c||null;}
function forceThemeColors(){return appearance.override==='always'||appearance.override==='dark'&&isDark();}
function adaptChapterColors(doc){const smart=appearance.override==='smart',force=forceThemeColors();if(!smart&&!force)return;
 const vars=themeVars(),paper=colorRGBA(vars.paper),ink=colorRGBA(vars.ink),link=colorRGBA(vars.link),view=doc.defaultView;
 // The outer reading canvas is always theme-colored in these modes, even when
 // the book has an inline important page background. Local boxes retain their
 // meaning in smart mode; raster and SVG artwork are not recolored.
 colorWrite(doc,doc.documentElement,'background-color',vars.paper);colorWrite(doc,doc.documentElement,'color',vars.ink);
 if(force)colorWrite(doc,doc.body,'background-color','transparent');
 const changes=[],root={bg:paper,unknown:view.getComputedStyle(doc.documentElement).backgroundImage!=='none',opacity:false,original:vars.ink,desired:vars.ink,link:false};
 function scan(el,parent){if(el.hasAttribute('data-flow-review')||el.hasAttribute('data-flow-mark'))return;
  const cs=view.getComputedStyle(el),tag=el.localName,raw=cs.color;
  if(el.namespaceURI===svgNS||tag==='img'){// Protect inherited currentColor in SVG artwork.
   if(el.namespaceURI===svgNS&&parent.desired!==parent.original)changes.push([el,'color',raw]);return;}
  const local=colorRGBA(cs.backgroundColor),fg=colorRGBA(raw),hasImage=cs.backgroundImage!=='none',faded=parent.opacity||Number(cs.opacity)<1||cs.mixBlendMode!=='normal'||cs.filter!=='none';
  let unknown=hasImage||!local||parent.unknown&&local[3]<1,bg=local?composite(local,parent.bg):parent.bg;
  const isLink=tag==='a'||parent.link;let desired=raw;
  if(force){if(el!==doc.body&&(!local||local[3]>0)){changes.push([el,'background-color','transparent']);bg=parent.bg;unknown=hasImage||parent.unknown;}desired=rgbText(isLink?link:ink);}
  else if(!unknown&&!faded&&local[3]>0&&(el===doc.body&&Math.max(...local.slice(0,3))-Math.min(...local.slice(0,3))<20||colorContrast(bg,paper)>=3&&((luminance(bg)>.5)!==(luminance(paper)>.5)))){bg=blendRGB(paper,bg,el===doc.body&&Math.max(...local.slice(0,3))-Math.min(...local.slice(0,3))<20?0:.22).map(Math.round);changes.push([el,'background-color',rgbText(bg)]);}
  if(smart&&fg&&!unknown&&!faded){const size=parseFloat(cs.fontSize),weight=parseInt(cs.fontWeight,10),target=size>=24||size>=18.6667&&weight>=700?3:4.5;const repaired=readableRGB(fg,bg,target);if(repaired)desired=rgbText(repaired);}
  if(force||desired!==raw||parent.desired!==parent.original&&raw===parent.original)changes.push([el,'color',desired]);
  if(!unknown&&!faded){for(const side of ['Top','Right','Bottom','Left']){if(cs['border'+side+'Style']==='none'||cs['border'+side+'Style']==='hidden'||parseFloat(cs['border'+side+'Width'])<=0)continue;const border=colorRGBA(cs['border'+side+'Color']);if(!border||!border[3])continue;const repaired=force?(readableRGB(ink,bg,3)||ink):readableRGB(border,bg,3);if(repaired)changes.push([el,'border-'+side.toLowerCase()+'-color',rgbText(repaired)]);}}
  const next={bg,unknown,opacity:faded,original:raw,desired,link:isLink};for(const child of el.children)scan(child,next);
 }
 scan(doc.body,root);for(const [el,prop,value] of changes)colorWrite(doc,el,prop,value);
}
// User highlights have their own opaque palette. Keep it unchanged and ensure
// their foreground is legible, including author colors that would clash with it.
function readableMarks(doc){for(const mark of doc.querySelectorAll('mark[data-flow-mark]')){const cs=doc.defaultView.getComputedStyle(mark),fg=colorRGBA(cs.color),bg=colorRGBA(cs.backgroundColor);if(!fg||!bg||bg[3]!==1)continue;const repaired=readableRGB(fg,bg,4.5);if(repaired)mark.style.setProperty('color',rgbText(repaired),'important');}}

// Reflowable pagination uses the same sanitized document and character offsets as continuous reading.
function paged(){return mode==='paged';}
function barHeight(part){return BAR_FIELDS.filter(k=>k.startsWith(part)).some(k=>appearance[k]!=='none')?26:0;}
function frameGeometry(doc){
 const a=appearance,w=Math.max(1,doc.defaultView.innerWidth),h=Math.max(1,innerHeight),top=barHeight('header'),bottom=barHeight('footer');
 const width=a.maxWidth?Math.min(w,Math.max(120,a.maxWidth)):w;
 const extra=Math.max(0,(w-width)/2),left=Math.min(w*.35,a.left+extra),right=Math.min(w*.35,a.right+extra);
 const available=Math.max(1,h-top-bottom),height=a.maxHeight?Math.min(available,Math.max(100,a.maxHeight)):available;
 const vextra=(available-height)/2,pt=Math.min(height*.3,a.top)+top+vextra,pb=Math.min(height*.3,a.bottom)+bottom+vextra;
 const count=(innerWidth>innerHeight?a.landscapeColumns:a.portraitColumns)||Math.max(1,Math.min(4,Math.floor(width/440)));
 const gap=left+right,cols=Math.max(1,Math.min(count,Math.floor((w+gap)/Math.max(1,100+gap))));
 return {w,h,width,left,right,pt,pb,cols,gap};
}
function applyPageLayout(doc){
 let style=doc.getElementById('shuheng-page-layout');if(!style){style=doc.createElement('style');style.id='shuheng-page-layout';doc.head.append(style);}
 const a=appearance,g=frameGeometry(doc);doc.documentElement.dataset.flowPaged=paged()?'1':'0';
 const sheet=style.sheet;if(sheet)sheet.disabled=true;
 const original=doc.defaultView.getComputedStyle(doc.body),originalMode=original.writingMode,originalDir=original.direction;
 if(sheet)sheet.disabled=false;
 const vertical=/^vertical-(rl|lr)$/.test(originalMode),verticalPaged=vertical&&paged();
 const progression=manifest?.page_progression_direction;
 const rtl=verticalPaged?originalMode==='vertical-rl':progression==='rtl'||(progression!=='ltr'&&originalDir==='rtl');
 doc.documentElement.dataset.flowRtl=rtl?'1':'0';doc.documentElement.dataset.flowVertical=vertical?'1':'0';
 const imgHeight=Math.max(48,innerHeight-barHeight('header')-barHeight('footer')-a.top-a.bottom);
 const imageRule=`body img{max-width:100%!important;max-height:${imgHeight}px!important;object-fit:contain!important;}body img[data-flow-cover]{${a.coverRatio==='preserve'?'width:auto!important;height:auto!important;':''}}body svg{max-width:100%!important;max-height:${imgHeight}px!important;}body img,body svg{break-inside:avoid;}`;
 if(paged()){
  style.textContent=`html{direction:${rtl?'rtl':'ltr'}!important;writing-mode:horizontal-tb!important;width:100%!important;height:${g.h}px!important;overflow:hidden!important;scroll-behavior:auto!important;}body{width:${g.w}px!important;height:${g.h}px!important;max-height:${g.h}px!important;min-height:0!important;margin:0!important;padding:${g.pt}px ${g.right}px ${g.pb}px ${g.left}px!important;writing-mode:${verticalPaged?originalMode:'horizontal-tb'}!important;direction:${verticalPaged?originalDir:rtl?'rtl':'ltr'}!important;column-count:${verticalPaged?'auto':g.cols}!important;column-gap:${g.gap}px!important;column-fill:auto!important;overflow:visible!important;touch-action:none!important;}${!verticalPaged&&originalDir!==(rtl?'rtl':'ltr')?'body > :where(:not([dir])){direction:'+originalDir+';}':''}body pre,body table{max-width:100%;overflow-wrap:anywhere;}body pre{white-space:pre-wrap!important;}${imageRule}body img,body svg{max-height:${Math.max(48,g.h-g.pt-g.pb)}px!important;}`;
 }else{
  style.textContent=`html,body{writing-mode:horizontal-tb!important;}body{padding-bottom:${Math.round(innerHeight*.35)}px!important;${a.maxWidth?'max-width:'+Math.max(120,a.maxWidth)+'px!important;margin-inline:auto!important;':''}}${imageRule}`;
  doc.defaultView.scrollTo(0,0);
 }
}
function pageWidth(e){return Math.max(1,e.frame.contentDocument.defaultView.innerWidth);}
function pageCount(e){const doc=e.frame.contentDocument,w=pageWidth(e);return Math.max(1,Math.ceil((doc.documentElement.scrollWidth-1)/w));}
function pageRtl(doc){return doc?.documentElement?.dataset.flowRtl==='1';}
function pageDirection(doc){const target=doc===document?readingEntry()?.frame?.contentDocument:doc;return pageRtl(target)?-1:1;}
function pageNumber(e){const doc=e.frame.contentDocument,w=pageWidth(e),x=Math.abs(doc.defaultView.scrollX),end=Math.max(0,doc.documentElement.scrollWidth-w);return Math.max(0,Math.min(pageCount(e)-1,end>0&&x>=end-1?pageCount(e)-1:Math.round(x/w)));}
function setPage(e,n){const doc=e.frame.contentDocument;doc.defaultView.scrollTo(pageDirection(doc)*Math.max(0,Math.min(pageCount(e)-1,n))*pageWidth(e),0);}
function pageAtRect(e,rect){if(!rect)return false;const doc=e.frame.contentDocument,w=pageWidth(e),x=doc.defaultView.scrollX;const pos=pageRtl(doc)?w-rect.right-x:rect.left+x;setPage(e,Math.floor((pos+.5)/w));clampTo(scrollY+e.frame.getBoundingClientRect().top);return true;}
function pageLocate(e,offset,ratio){const doc=e.frame.contentDocument;const range=Number.isInteger(offset)&&offset>=0&&offset<doc.body.textContent.length?rangeAt(doc,offset,offset+1):null;const rect=range?.getBoundingClientRect();if(rect?.height)return pageAtRect(e,rect);setPage(e,Math.round(Math.max(0,Math.min(1,ratio||0))*(pageCount(e)-1)));clampTo(scrollY+e.frame.getBoundingClientRect().top);return true;}
let turningPage=false;
async function turnPage(dir){
 if(!paged()||busy||turningPage||modalOpen()||overlay||inkSession||selectionDrag||selectionHold||!chrome.hidden)return;
 const e=readingEntry();if(!e)return;turningPage=true;dismissSelection();viewportPinned=false;
 try{const n=pageNumber(e)+dir;if(n>=0&&n<pageCount(e)){setPage(e,n);queuePosition();refreshRunning();}else{const i=e.index+dir;if(i<0||i>=spine.length)return;await go(i);const next=chapterEntry(spine[i]);if(next){setPage(next,dir>0?0:pageCount(next)-1);savePosition();}}}finally{turningPage=false;}
}
function bindPageInput(doc){
 let start=null,lastWheel=0;
 doc.addEventListener('touchstart',ev=>{if(!paged()||ev.touches.length!==1||ev.target.closest?.('#reader-menu,.reader-secondary,#selection-tools,#flow-selection-layer,#flow-image-viewer,#flow-footnote-overlay')){start=null;return;}const t=ev.touches[0];start={x:t.clientX,y:t.clientY};},{passive:true});
 doc.addEventListener('touchmove',ev=>{if(ev.touches.length!==1){start=null;return;}if(paged()&&start&&!selectionHold&&!selectionDrag&&ev.cancelable)ev.preventDefault();},{passive:false});
 doc.addEventListener('touchend',ev=>{const s=start;start=null;if(!paged()||!s||selected||ev.touches.length)return;const t=ev.changedTouches[0];if(!t)return;const dx=s.x-t.clientX,dy=s.y-t.clientY;if(Math.abs(dx)>=40&&Math.abs(dx)>Math.abs(dy)*1.3){if(ev.cancelable)ev.preventDefault();turnPage((dx>0?1:-1)*pageDirection(doc));}}, {passive:false});
 doc.addEventListener('touchcancel',()=>start=null,{passive:true});
 doc.addEventListener('wheel',ev=>{if(!paged()||ev.ctrlKey||!chrome.hidden||modalOpen()||overlay||inkSession)return;ev.preventDefault();if(performance.now()-lastWheel<280)return;const delta=Math.abs(ev.deltaX)>Math.abs(ev.deltaY)?ev.deltaX:ev.deltaY;if(delta){lastWheel=performance.now();turnPage(Math.sign(delta)*(Math.abs(ev.deltaX)>Math.abs(ev.deltaY)?pageDirection(doc):1));}},{passive:false});
 doc.addEventListener('keydown',ev=>{if(!paged()||ev.target.closest?.('input,textarea,select,button')||!chrome.hidden||modalOpen()||overlay||inkSession)return;const dir=ev.key==='PageDown'?1:ev.key==='PageUp'?-1:ev.key==='ArrowRight'?pageDirection(doc):ev.key==='ArrowLeft'?-pageDirection(doc):0;if(dir){ev.preventDefault();turnPage(dir);}});
}
let runningRate=null;
window.portSetRunningRate=(keyValue,ms,units)=>{if(keyValue!==key)return;runningRate=Number.isFinite(ms)&&Number.isFinite(units)&&ms>=60000&&units>=30?ms/units:null;refreshRunning();};
function remainingLabel(units){if(!runningRate||!Number.isFinite(units)||units<0)return '';const m=Math.ceil(units*runningRate/60000);return m<60?m+' 分钟':Math.floor(m/60)+' 小时 '+m%60+' 分钟';}
let runningLengths=null,runningTop=null;
function topChapterTitle(n){if(!spine)return '';if(!runningTop){runningTop=[];for(const row of manifest?.toc?.children||[]){let stack=[row],min=Infinity;while(stack.length){const v=stack.pop();if(!v||typeof v!=='object')continue;const i=spineIndex(v.dest);if(i>=0)min=Math.min(min,i);if(Array.isArray(v.children))stack.push(...v.children);}if(Number.isFinite(min)&&row.title)runningTop.push({index:min,title:row.title});}runningTop.sort((a,b)=>a.index-b.index);}return runningTop.filter(r=>r.index<=n).at(-1)?.title||'';}

function refreshRunning(){
 if(!BAR_FIELDS.some(k=>appearance[k]!=='none')){for(const part of ['header','footer'])$('flow-'+part).hidden=true;return;}
 const e=readingEntry();for(const part of ['header','footer']){const host=$('flow-'+part);host.hidden=!barHeight(part);if(host.hidden)continue;for(const side of ['Left','Center','Right']){const type=appearance[part+side],n=e?.index||0,pg=e&&paged()?pageNumber(e):0,count=e&&paged()?pageCount(e):1;
 const ratio=e?(paged()?pg/Math.max(1,count-1):Math.max(0,Math.min(1,-e.frame.getBoundingClientRect().top/Math.max(1,e.frame.clientHeight)))):0;
 const group=spine&&logicalGroup(n),chapter=group?.title||'';
 const len=i=>Number(manifest?.files?.[spine[i]]?.length)||1;
 if(spine&&!runningLengths){runningLengths=[0];for(let j=0;j<spine.length;j++)runningLengths.push(runningLengths[j]+len(j));}const prefix=i=>runningLengths?.[i]||0;
 const fullLength=Number(manifest?.spine_length)||spine?.length||1,at=spine?(prefix(n)+len(n)*ratio):0,whole=Math.max(0,Math.min(1,at/fullLength));
 const groupStart=group?prefix(group.start):0,groupEnd=group?prefix(group.end+1):fullLength,groupRatio=Math.max(0,Math.min(1,(at-groupStart)/Math.max(1,groupEnd-groupStart)));
 const units=Number(manifest?.sh_stats_chars||0)+Number(manifest?.sh_stats_words||0),unitPerLength=units/fullLength;
 const values={none:'',title:meta?.title||'',author:Array.isArray(meta?.authors)?meta.authors.join('、'):meta?.author||'',series:meta?.series||'',chapter:chapter||'第 '+(n+1)+' 节',topChapter:topChapterTitle(n)||chapter||'第 '+(n+1)+' 节',clock:new Date().toLocaleTimeString([], {hour:'2-digit',minute:'2-digit'}),progress:spine?.length?(whole*100).toFixed(1)+'%':'',chapterProgress:(groupRatio*100).toFixed(0)+'%',page:paged()?String(pg+1):'',chapterPage:paged()?(pg+1)+' / '+count:'',remaining:units>0?remainingLabel(Math.max(0,fullLength-at)*unitPerLength):'',chapterRemaining:units>0?remainingLabel(Math.max(0,groupEnd-at)*unitPerLength):''};
 host.querySelector('[data-side='+side+']').textContent=values[type]||'';}}
}

function chapterAppearance(doc,note=false){clearColorAdaptation(doc);applyTheme(doc.documentElement);let style=doc.getElementById('shuheng-flow-layout');if(!style){style=doc.createElement('style');style.id='shuheng-flow-layout';doc.head.append(style);}const a=appearance,vars=themeVars();let css=`html{height:auto!important;min-height:0!important;overflow:hidden!important;} :where(html){background-color:${vars.paper};color:${vars.ink};}body{display:flow-root!important;box-sizing:border-box!important;height:auto!important;min-height:0!important;max-height:none!important;overflow:visible!important;margin:0!important;padding:${a.top}px ${a.right}px ${a.bottom}px ${a.left}px!important;}img,svg{max-width:100%!important;}`;
 const bodyText='body,body p,body div,body span,body li,body dd,body dt,body blockquote,body td,body th,body a';
 if(a.size)css+=`html,${bodyText}{font-size:${a.size}px!important;}`;
 if(a.line)css+=`body,body p,body div,body li,body blockquote,body td,body th{line-height:${a.line}!important;}`;
 if(a.para>=0)css+=`body p{margin-bottom:${a.para}em!important;}`;
 let fontCSS="";const usedFaces=new Set();function familyFor(name,generic,script=''){if(name===RETIRED_FONT&&!fontRows.has(name))name=DEFAULT_FONT;const faces=fontRows.get(name);if(!faces?.length)return generic;const alias='ShuhengFlowFont_'+faces[0].id+(script?'_'+script:'');const ranges=script==='han'?'unicode-range:U+2E80-2FFF,U+3000-303F,U+3100-312F,U+31A0-31BF,U+3400-4DBF,U+4E00-9FFF,U+F900-FAFF,U+FF00-FFEF,U+20000-323AF;':script==='west'?'unicode-range:U+0000-024F,U+0250-02AF,U+0300-036F,U+0370-052F,U+1C80-1C8F,U+1D00-1DBF,U+1E00-1FFF,U+2C60-2C7F,U+2DE0-2DFF,U+A640-A69F,U+A720-A7FF,U+AB30-AB6F,U+10780-107BF,U+1DF00-1DFFF;':'';if(!usedFaces.has(alias)){usedFaces.add(alias);for(const f of faces)fontCSS+=mobile.fontFaceCSS(alias,f,ranges);}return `"${alias}"${generic?','+generic:''}`;}
 let family=a.font==='@system'?'system-ui,sans-serif':a.font==='@advanced'?familyFor(a[a.standard],FONT_GENERIC[a.standard]):(fontRows.has(a.font)||a.font===RETIRED_FONT)?familyFor(a.font,'serif'):'';
 const scriptFamilies=[a.han&&(fontRows.has(a.han)||a.han===RETIRED_FONT)?familyFor(a.han,'','han'):'',a.west&&(fontRows.has(a.west)||a.west===RETIRED_FONT)?familyFor(a.west,'','west'):''].filter(Boolean);if(scriptFamilies.length)family=[...scriptFamilies,family||'serif'].join(',');
 if(family)css+=`${bodyText},body h1,body h2,body h3,body h4,body h5,body h6{font-family:${family}!important;}`;
 if(a.font==='@advanced'){const mono=familyFor(a.mono,'monospace');css+=`body pre,body code,body kbd,body samp,body pre *,body code *,body kbd *,body samp *{font-family:${mono}!important;}`;}
 // User rules intentionally follow the ordinary font/spacing controls; forced theme colors retain priority.
 css+=compileUserCSS(a.userCSS,a.override==='always'||a.override==='dark'&&isDark(a));
 css+=`html,body,body *{-webkit-user-select:none!important;user-select:none!important;-webkit-touch-callout:none!important;}`;
 let fontStyle=doc.getElementById('shuheng-flow-fonts');if(!fontStyle){fontStyle=doc.createElement('style');fontStyle.id='shuheng-flow-fonts';doc.head.append(fontStyle);}if(fontStyle.textContent!==fontCSS)fontStyle.textContent=fontCSS;
 if(style.textContent!==css)style.textContent=css;
 if(!note)applyPageLayout(doc);adaptChapterColors(doc);
}
let appearanceRevision=0;
function reanchorAfterFontLoad(entry,restore){
 const fonts=entry.frame.contentDocument.fonts;
 if(fonts?.status!=='loading')return;
 const revision=appearanceRevision,nav=navigationSerial,top=entry.frame.getBoundingClientRect().top,x=entry.frame.contentDocument.defaultView.scrollX;
 // Decoded fonts can rewrap lines. Keep a newer navigation or scroll in place.
 fonts.ready.then(()=>{
  if(revision!==appearanceRevision||nav!==navigationSerial||gate||auto||
     !entry.frame.isConnected||Math.abs(entry.frame.getBoundingClientRect().top-top)>2||paged()&&Math.abs(entry.frame.contentDocument.defaultView.scrollX-x)>2)return;
  measure(entry);
  if(restore()){resetStatsAnchor();schedule();queuePosition();}
 });
}
function scrollToTextTop(entry,top){
 let y=scrollY+entry.frame.getBoundingClientRect().top+Math.max(0,top-8)-header();
 if(mode==='confirm'){
  const b=bounds(entry.index);
  if(b)y=Math.max(b.lo,Math.min(b.hi,y));
 }
 clampTo(y);
}
function restoreAppearanceAnchor(entry,position){
 const doc=entry.frame.contentDocument;
 if(!Number.isInteger(position.offset))return paged()?pageLocate(entry,null,position.ratio):false;
 const range=rangeAt(doc,position.offset,Math.min(doc.body.textContent.length,position.offset+1));
 const rect=range?.getBoundingClientRect();
 if(!rect?.height)return false;
 if(paged())return pageAtRect(entry,rect);
 scrollToTextTop(entry,rect.top);
 return true;
}
function refreshAppearance(){
 resetStatsAnchor();
 ++appearanceRevision;
 const entry=readingEntry(),position=entry?currentViewportPosition():null,old=anchor(),locked=gate?.dir;viewportPinned=false;
 applyTheme(document.documentElement);refreshColorPicker();
 for(const f of frames){
  if(!f.ready)continue;
  chapterAppearance(f.frame.contentDocument);applyMarks(f);measure(f);
 }
 if(locked&&mode==='confirm'){
  const b=bounds();if(b)clampTo(locked>0?b.hi:b.lo);
 }else if(entry&&position&&restoreAppearanceAnchor(entry,position)){
  viewportAnchor=position;viewportAnchorY=scrollY;viewportPinned=Number.isInteger(position.offset);
  reanchorAfterFontLoad(entry,()=>restoreAppearanceAnchor(entry,position));
 }else compensate(old);
 refreshRunning();schedule();queuePosition();
}
function persistAppearance(next,scope=appearanceScope()){if(scope==='book'&&!BOOK_APPEAR)return false;try{localStorage.setItem(scope==='book'?BOOK_APPEAR:APPEAR,JSON.stringify(next));if(scope==='book')bookAppearance=next;else globalAppearance=next;appearance=bookAppearance||globalAppearance;return true;}catch(_){return false;}}
function fontOptions(select,value,base){select.replaceChildren();for(const [v,label] of [...base,...[...fontRows.keys()].map(n=>[n,n])]){const o=document.createElement('option');o.value=v;o.textContent=label;select.append(o);}if(![...select.options].some(o=>o.value===value)){const o=document.createElement('option');o.value=value;o.textContent=value+(value===RETIRED_FONT?'（已移除，使用思源宋体）':'（未加载）');select.append(o);}select.value=value;}
function fillFontOptions(draft=appearance){fontOptions($('format-font'),draft.font,[['@original','原书字体'],['@system','系统默认'],['@advanced','使用高级设置']]);for(const f of ['serif','sans','mono','han','west'])fontOptions($('format-'+f),draft[f],[['',f==='han'||f==='west'?'跟随普通字体':'系统默认']]);}
function updateCustomFields(){$('format-custom-colors').hidden=$('format-theme').value!=='shuheng-custom';}
$('format-theme').onchange=updateCustomFields;
function fillFormat(){const draft=scopeDraft();const fields=['theme','override','size','line','para','left','right','top','bottom','standard','userCSS','portraitColumns','landscapeColumns','maxWidth','maxHeight','coverRatio','headerLeft','headerCenter','headerRight','footerLeft','footerCenter','footerRight'];for(const f of fields)$('format-'+f).value=draft[f];fillFontOptions(draft);const colors=appearanceColors(draft);['bg','fg','accent'].forEach((k,i)=>$('format-color-'+k).value=colors[i]);updateCustomFields();scopeStatus();}
function loadFontCatalog(){collectFonts();if(fontLoading||fontCatalogLoaded||!/^https?:$/.test(location.protocol))return; fontLoading=true;const script=document.createElement('script');script.src='/__system_fonts__.js';script.onload=()=>{fontLoading=false;fontCatalogLoaded=true;collectFonts();if(!$('format-panel').hidden){const draft={};for(const f of ['font','serif','sans','mono','han','west'])draft[f]=$('format-'+f).value;fillFontOptions(draft);}if(appearance.font==='@advanced'||appearance.font!==DEFAULT_FONT&&fontRows.has(appearance.font)||appearance.han||appearance.west)refreshAppearance();if(quickFormatOpen)openQuickFormat();};script.onerror=()=>{fontLoading=false;$('format-status').textContent='系统字体列表加载失败';};document.head.append(script);}
$('format-scope').onchange=()=>{fillFormat();$('format-status').textContent='已切换编辑范围，未保存的修改已放弃';};
$('format-inherit').onclick=()=>{if(!inheritAppearance()){$('format-status').textContent='恢复全局排版失败';return;}$('format-scope').value='global';refreshAppearance();fillFormat();$('format-status').textContent='';};
$('format-save').onclick=()=>{const draft={...scopeDraft(),theme:$('format-theme').value,override:$('format-override').value,font:$('format-font').value,standard:$('format-standard').value,serif:$('format-serif').value,sans:$('format-sans').value,mono:$('format-mono').value,han:$('format-han').value,west:$('format-west').value,userCSS:$('format-userCSS').value};if(draft.theme==='shuheng-custom'){draft.customColors=['bg','fg','accent'].map(k=>$('format-color-'+k).value);if(!validColors(draft.customColors)){$('format-status').textContent='正文与背景对比度至少 4.5:1，强调色与背景至少 3:1';return;}}try{compileUserCSS(draft.userCSS);}catch(e){$('format-status').textContent=e.message;return;}for(const f of ['size','line','para','left','right','top','bottom','portraitColumns','landscapeColumns','maxWidth','maxHeight']){const input=$('format-'+f);if(!input.value.trim()||!input.checkValidity()){$('format-status').textContent='请输入有效的排版数值';return;}draft[f]=Number(input.value);}for(const f of ['coverRatio',...BAR_FIELDS])draft[f]=$('format-'+f).value;if(!$('format-advanced').hidden&&['standard','serif','sans','mono'].some(k=>draft[k]!==scopeDraft()[k]))draft.font='@advanced';const next=validatedAppearance(draft);if(['size','line','para'].some(k=>next[k]!==draft[k])){$('format-status').textContent='字号应为 0 或 8–64；行距为 0 或 1–2.4；段距为 -1 或 0–2';return;}if(!persistAppearance(next,$('format-scope').value)){$('format-status').textContent='保存失败，设置未改变';return;}refreshAppearance();openSettings();};
$('format-reset').onclick=()=>{if(!persistAppearance({...DEFAULT_APPEAR},$('format-scope').value)){$('format-status').textContent='保存失败，设置未改变';return;}refreshAppearance();fillFormat();$('format-status').textContent='';};
function markShade(color){return COLORS[owns(COLORS,color)?color:'yellow'][isDark()?1:0];}
function colorButton(color,current,fn){const b=document.createElement('button'),dot=document.createElement('span');b.type='button';b.className='color-dot';bindControlTip(b);b.setAttribute('aria-label',COLORS[color][2]);b.setAttribute('aria-pressed',String(color===current));b.style.setProperty('--dot',markShade(color));b.append(dot);b.addEventListener('pointerdown',e=>e.preventDefault());b.onclick=fn;return b;}
function showSelectionColors(show){
 $('selection-actions').hidden=show;
 $('color-palette').hidden=!show;
 $('mark-color').setAttribute('aria-expanded',String(show));
 if(show)$('color-palette').scrollLeft=0;
 hideControlTip();
 scheduleSelectionTools();
}
const NEXT_MARK_COLOR='shuheng.reader.nextHighlightColor';
function nextHighlightColor(){try{const c=localStorage.getItem(NEXT_MARK_COLOR);if(owns(COLORS,c))return c;}catch(_){}return appearance.color;}
function refreshColorPicker(){
 const palette=window.PortHighlightPalette;
 const makeStyle=({which})=>({key:which,highlight_shade:()=>markShade(which)});
 const current=selectedHighlight()?.color||nextHighlightColor();
 $('add-highlight').style.setProperty('--next-mark-color',markShade(nextHighlightColor()));
 const action=palette.control('更换高亮颜色',markShade(current),false,()=>showSelectionColors(true));
 action.hidden=!markEditingId;
 action.id='mark-color';
 action.setAttribute('aria-controls','color-palette');
 action.setAttribute('aria-expanded',String(!$('color-palette').hidden));
 bindControlTip(action);bindSelectionTap(action);
 $('mark-color').replaceWith(action);
 palette.render($('color-palette'),{
  makeStyle,current:makeStyle({which:current}),dark:isDark(),
  choose:style=>{
   const highlight=selectedHighlight();
   if(!markEditingId||!highlight||highlight.id!==markEditingId)return;
   if(!changeSelectedHighlight(highlight,{...highlight,color:style.key}))return;
   try{localStorage.setItem(NEXT_MARK_COLOR,style.key);}catch(_){recordStatus('高亮已更改，默认颜色保存失败');}
   refreshColorPicker();
  },
  back:()=>showSelectionColors(false)
 });
 for(const control of $('color-palette').children){bindControlTip(control);bindSelectionTap(control);}
}

const status=t=>{const el=$('status');if(el.textContent!==t)el.textContent=t;const loading=$('reader-loading');const waiting=t.startsWith('正在'),error=t.startsWith('无法'),warning=t.includes('失败')||t.includes('安全限制');el.hidden=!(error||warning);loading.hidden=!(waiting||error);if(!loading.hidden)loading.textContent=t;if(error)setMenu(true);};
const pathFor=name=>'/book/'+name.split('/').map(encodeURIComponent).join('/');
// Confirmation gate: only a fresh input sequence may release a boundary.
let mode='continuous',active=0,gate=null,transition=null,serial=0,touch=null,wheelTime=-Infinity,wheelDir=0,wheelSerial=0;
try{const m=localStorage.getItem('shuheng.flow.crossMode.v1');if(['confirm','paged'].includes(m))mode=m;}catch(_){}
const REFERENCE_KEY='shuheng.flow.reference.v1';let referenceMode=false;try{referenceMode=localStorage.getItem(REFERENCE_KEY)==='true';}catch(_){}
function applyReferenceMode(entry){const doc=entry?.frame?.contentDocument;if(!doc?.body)return;let style=doc.getElementById('shuheng-reference-mode');if(!style){style=doc.createElement('style');style.id='shuheng-reference-mode';doc.head.append(style);}doc.body.classList.toggle('calibre-reference-mode',referenceMode);if(referenceMode){const paragraphs=doc.body.querySelectorAll('p');paragraphs.forEach((p,i)=>p.setAttribute('data-calibre-ref-num',entry.index+'.'+(i+1)));style.textContent='body.calibre-reference-mode p[data-calibre-ref-num]::before{content:attr(data-calibre-ref-num)!important;display:inline-block!important;vertical-align:middle!important;margin-inline-end:.55em!important;padding:0 .25em!important;border:1px solid var(--line)!important;border-radius:3px!important;background:var(--surface)!important;color:var(--muted)!important;font-size:.68em!important;font-weight:700!important;line-height:1.45!important;text-indent:0!important;white-space:nowrap!important;}';}else{for(const p of doc.querySelectorAll('p[data-calibre-ref-num]'))p.removeAttribute('data-calibre-ref-num');style.textContent='';}}
function toggleReferenceMode(){const next=!referenceMode;try{localStorage.setItem(REFERENCE_KEY,String(next));}catch(_){toastChrome('参考模式设置保存失败');return false;}referenceMode=next;for(const e of frames)if(e.ready)applyReferenceMode(e);toastChrome(referenceMode?'已开启参考模式':'已关闭参考模式');return true;}
function jumpToReference(value){const m=/^(\d{1,5})\.(\d{1,6})$/.exec(String(value||'').trim());if(!m){recordStatus('编号格式应为：章节序号.段落序号，例如 0.12');return false;}const index=Number(m[1]),paragraph=Number(m[2]);if(index<0||index>=spine.length||paragraph<1){recordStatus('参考编号超出范围');return false;}go(index).then(()=>{const e=chapterEntry(spine[index]);if(!e)return;applyReferenceMode(e);const p=[...e.frame.contentDocument.querySelectorAll('p[data-calibre-ref-num]')].find(x=>x.dataset.calibreRefNum===index+'.'+paragraph);if(!p){recordStatus('没有找到对应段落编号');return;}const rect=p.getBoundingClientRect();if(paged())pageAtRect(e,rect);else window.scrollTo(0,scrollY+e.frame.getBoundingClientRect().top+rect.top);lastY=scrollY;savePosition();schedule();}).catch(()=>recordStatus('参考编号跳转失败'));return true;}
function openReferenceJump(){showMenuPanel(container=>{const panel=mobile.panel(container,'按段落编号跳转',()=>setMenu(false));const form=document.createElement('form'),label=document.createElement('label'),input=document.createElement('input'),help=document.createElement('p');label.textContent='章节序号.段落序号';input.type='text';input.inputMode='decimal';input.placeholder='0.12';input.maxLength=12;input.required=true;input.setAttribute('aria-label','参考编号');help.textContent='参考编号沿用经典阅读器格式，例如 0.12 表示第 0 个正文文件中的第 12 个段落。';help.style.cssText='font-size:12px;color:var(--muted);';label.append(input);form.append(label,help,mobile.button(null,'跳转',()=>form.requestSubmit()));form.onsubmit=ev=>{ev.preventDefault();if(jumpToReference(input.value))setMenu(false);};panel.append(form);input.focus({preventScroll:true});});}
document.documentElement.classList.toggle('flow-paged',mode==='paged');
$('cross-mode').value=mode;
function showGate(){const tip=$('boundary-tip');tip.hidden=!gate;tip.textContent=gate?(gate.dir>0?'已到达章节末尾，再次上滑继续':'已到达章节开头，再次下滑继续'):'';}
function resetGate(index=active){active=logicalGroup(index).start;gate=null;transition=null;touch=null;wheelTime=-Infinity;showGate();}
function logicalGroup(index){return groupForIndex[index]||{start:index,end:index};}
function neighborIndex(index,dir){const g=logicalGroup(index);return dir>0?g.end+1:g.start-1;}
function bounds(index=active){const g=logicalGroup(index),a=frames.find(f=>f.index===g.start&&f.ready),z=frames.find(f=>f.index===g.end&&f.ready);
 const lo=a?scrollY+a.frame.getBoundingClientRect().top-header():-Infinity;
 const end=z?scrollY+z.frame.getBoundingClientRect().bottom-innerHeight:Infinity;
 return {lo,hi:Math.max(lo,end)};}
function neighbor(dir){const i=neighborIndex(active,dir);return i>=0&&i<spine.length;}
function clampTo(y){if(Number.isFinite(y)&&Math.abs(scrollY-y)>.5)window.scrollTo(0,Math.max(0,y));lastY=scrollY;}
function arm(dir,id){if(gate&&gate.index===active&&gate.dir===dir)return;gate={index:active,dir,id};showGate();}
function release(dir,id){if(!gate||gate.dir!==dir||gate.index!==active||gate.id===id)return false;
 const next=frames.find(f=>f.index===neighborIndex(active,dir)&&f.ready);if(!next){schedule();return false;}
 const from=active;active=logicalGroup(next.index).start;transition={from,dir};gate=null;showGate();return true;}
function reverseTransition(dir,y){if(!transition)return;const b=bounds();if(!b){transition=null;return;}
 const entered=transition.dir>0?y>=b.lo-2:y<=b.hi+2;
 if(entered){transition=null;return;}
 if(dir===-transition.dir){active=transition.from;transition=null;gate=null;showGate();}}
function intent(dir,id){if(mode!=='confirm'||busy||!dir)return false;reverseTransition(dir,scrollY);const b=bounds();if(!b)return false;
 if(gate&&dir!==gate.dir){gate=null;showGate();return false;}
 if(!neighbor(dir))return false;const edge=dir>0?scrollY>=b.hi-2:scrollY<=b.lo+2;
 if(!edge)return false;if(gate&&release(dir,id))return false;arm(dir,id);clampTo(dir>0?b.hi:b.lo);return true;}
function guardScroll(y,old){if(mode!=='confirm'||busy||Math.abs(y-old)<.5)return;const dir=y>old?1:-1;reverseTransition(dir,y);const b=bounds();if(!b)return;
 if(gate&&dir!==gate.dir){gate=null;showGate();}
 if(!neighbor(dir))return;const edge=dir>0?b.hi:b.lo;
 if(dir*(y-edge)>=-1){arm(dir,serial);clampTo(edge);}}
function bindInput(doc){
 doc.addEventListener('touchstart',e=>{if(e.target.closest?.('#reader-menu,#records-panel,#selection-tools,#flow-selection-layer,#search-panel,#flow-image-viewer,#flow-footnote-overlay')||e.touches.length!==1){touch=null;return;}const t=e.touches[0];touch={id:++serial,x:t.clientX,y:t.clientY,dir:0};},{passive:true});
 doc.addEventListener('touchmove',e=>{if(!touch||e.touches.length!==1){touch=null;return;}const t=e.touches[0],dy=touch.y-t.clientY,dx=t.clientX-touch.x;
 if(Math.abs(dx)>24&&Math.abs(dx)>Math.abs(dy)){touch=null;return;}if(Math.abs(dy)<18||Math.abs(dy)<Math.abs(dx)*1.3)return;
 const dir=dy>0?1:-1;if(touch.dir&&dir!==touch.dir){touch=null;return;}touch.dir=dir;
 if(selectionDrag||selectionHold)return;
 const sel=doc.getSelection();if(sel&&!sel.isCollapsed)return;
 if(intent(dir,touch.id)&&e.cancelable)e.preventDefault();},{passive:false});
 doc.addEventListener('touchend',e=>{if(!e.touches.length)touch=null;},{passive:true});doc.addEventListener('touchcancel',()=>touch=null,{passive:true});
 doc.addEventListener('wheel',e=>{if(e.target.closest?.('#reader-menu,#records-panel,#selection-tools,#flow-selection-layer,#search-panel,#flow-image-viewer,#flow-footnote-overlay')||e.ctrlKey||Math.abs(e.deltaY)<=Math.abs(e.deltaX)||!e.deltaY)return;const dir=e.deltaY>0?1:-1,now=performance.now();if(now-wheelTime>250||dir!==wheelDir){wheelSerial=++serial;wheelDir=dir;}wheelTime=now;if(intent(dir,wheelSerial)&&e.cancelable)e.preventDefault();},{passive:false});
}
bindInput(document);bindPageInput(document);
function changeCrossMode(next){
 if(next===mode)return;
 try{localStorage.setItem('shuheng.flow.crossMode.v1',next);}
 catch(_){$('cross-mode').value=mode;toastChrome('跨章模式保存失败');return;}
 const old=readingEntry(),position=currentViewportPosition(),wasPaged=paged();viewportPinned=false;stopAuto();dismissSelection();mode=next;$('cross-mode').value=mode;document.documentElement.classList.toggle('flow-paged',paged());
 resetGate(old?.index||0);if(wasPaged!==paged()){for(const e of frames){if(e.ready){applyPageLayout(e.frame.contentDocument);measure(e);}}if(old&&position){if(!restoreAppearanceAnchor(old,position))scrollToTextTop(old,Math.min(position.ratio*old.frame.clientHeight,Math.max(0,old.frame.clientHeight-innerHeight))); viewportAnchor=position;viewportAnchorY=scrollY;viewportPinned=Number.isInteger(position.offset);}}else frames.forEach(e=>measure(e));refreshRunning();queuePosition();
 if(mode==='confirm'){const b=bounds();if(b)clampTo(Math.min(b.hi,Math.max(b.lo,scrollY)));}
 schedule();
}
$('cross-mode').onchange=()=>changeCrossMode($('cross-mode').value);

// Coalesce TOC targets in the same spine resource. Never infer offsets in unloaded files.
function buildReviewGroups(){
 const byName=new Map(spine.map((n,i)=>[n,i])),starts=new Map(),stack=[manifest.toc];let count=0;
 while(stack.length&&count++<100000){const n=stack.pop();if(!n||typeof n!=='object')continue;const i=byName.get(n.dest);if(i!==undefined){if(!starts.has(i))starts.set(i,{title:typeof n.title==='string'&&n.title.trim()?n.title.trim().slice(0,300):`第 ${i+1} 节`,targets:1,anchored:typeof n.frag==='string'&&!!n.frag});else{starts.get(i).targets++;starts.get(i).anchored||=typeof n.frag==='string'&&!!n.frag;}}if(Array.isArray(n.children))for(let j=n.children.length-1;j>=0;j--)stack.push(n.children[j]);}
 // Some adapters expose storage partitions rather than semantic chapters.
 const format=String(manifest.book_format||'').toUpperCase();
 if(['TXT','MOBI','HTML','RTF'].includes(format)){starts.clear();starts.set(0,{title:'全文',targets:0,whole:true});}
 else if(format==='DOCX'&&starts.size&&[...starts.values()].every(n=>!n.anchored&&(/^第\s*\d+\s*节$/.test(n.title)||n.title==='注释'||n.title==='正文'))){const notes=[...starts].filter(([i,n])=>spine[i]==='notes.xhtml'&&n.title==='注释');starts.clear();starts.set(0,{title:'正文',targets:0});for(const [i,n] of notes)if(i>0)starts.set(i,n);}
 else if(!starts.size&&['FB2','FB2.ZIP','AZW3','DOCX','MD','MARKDOWN'].includes(format)){starts.set(0,{title:'全文',targets:0,whole:true});}
 if(!starts.size)spine.forEach((_,i)=>starts.set(i,{title:`第 ${i+1} 节`,targets:1}));else if(!starts.has(0))starts.set(0,{title:'卷首部分',targets:0});
 const indices=[...starts.keys()].sort((a,b)=>a-b);groupForIndex=[];indices.forEach((start,j)=>{const g={start,end:(indices[j+1]??spine.length)-1,key:spine[start],...starts.get(start)};for(let i=g.start;i<=g.end;i++)groupForIndex[i]=g;});
}
function installReviewEntry(entry){const g=groupForIndex[entry.index];if(!g||g.end!==entry.index)return;
 const doc=entry.frame.contentDocument,host=doc.createElement('div');host.setAttribute('data-flow-review','');host.style.cssText='display:block!important;position:static!important;float:none!important;clear:both!important;width:100%!important;margin:12px 0 4px!important;padding:0!important;';
 // Shadow tree contributes no text to the existing light-DOM character offsets.
 const shadow=host.attachShadow({mode:'open'}),style=doc.createElement('style'),b=doc.createElement('button');style.textContent=':host{all:initial;display:block!important}button{display:flex;align-items:center;justify-content:center;gap:9px;margin:auto;min-height:44px;padding:4px 14px;border:0;background:transparent;color:var(--muted,#81786b);font:12px system-ui,sans-serif;cursor:pointer}button::before,button::after{content:"";width:24px;height:1px;background:currentColor;opacity:.4}button:focus-visible{outline:1px solid currentColor;border-radius:4px}';b.type='button';b.textContent=g.whole?'全文回顾':'本章回顾';b.setAttribute('aria-label',`${g.title}：${b.textContent}`);b.addEventListener('click',ev=>{ev.stopPropagation();openReview(g);});shadow.append(style,b);doc.body.append(host);
}
// Record offsets use sanitized light-DOM UTF-16 text; native SQLite is the sole record store.
const recordLease=new URLSearchParams(location.search).get('recordLease')||'', LIMIT=1000000;
let records={version:1,position:null,items:[]}, selected=null, timer=0, restoring=false, storageOK=true, editing=null;
const recordStatus=t=>{$('record-status').textContent=t;toastChrome(t);};
try{if(key){const raw=window.ShuhengRecords.read(key,recordLease);if(raw===null||typeof raw!=='string')throw Error('记录读取失败');if(raw){const d=JSON.parse(raw);if(raw.length>LIMIT||d.version!==1||!Array.isArray(d.items)||d.items.length>500)throw Error('记录格式不支持');records=d;}}}catch(e){storageOK=false;recordStatus('记录读取失败，已禁止覆盖');}
function commit(next,quiet=false){try{if(!storageOK||!key)throw Error('记录存储不可用');const raw=JSON.stringify(next);if(raw.length>LIMIT)throw Error('本书记录容量已满');if(!window.ShuhengRecords.write(key,recordLease,raw))throw Error('数据库写入失败');records=next;$('record-status').textContent='';return true;}catch(e){recordStatus('保存失败：'+e.message);return false;}}
function textNodes(doc){const w=doc.createTreeWalker(doc.body,NodeFilter.SHOW_TEXT);const out=[];let n,offset=0;while((n=w.nextNode())){const end=offset+n.length;out.push({n,start:offset,end});offset=end;}return out;}
function offsetOf(doc,node,off){if(!node||!doc.body.contains(node))return null;try{const r=doc.createRange();r.selectNodeContents(doc.body);r.setEnd(node,off);return r.toString().length;}catch(_){return null;}}
function rangeAt(doc,start,end){if(!Number.isInteger(start)||!Number.isInteger(end)||start<0||end<start)return null;const ns=textNodes(doc);const a=ns.find(x=>x.start<=start&&start<x.end)||ns.find(x=>x.end===start),b=ns.find(x=>x.start<end&&end<=x.end)||ns.find(x=>x.start===end);if(!a||!b)return null;try{const r=doc.createRange();r.setStart(a.n,start-a.start);r.setEnd(b.n,end-b.start);return r;}catch(_){return null;}}
function chapterEntry(name){return frames.find(e=>e.ready&&spine[e.index]===name);}
// WebView may deliver a native click after a synthesized touch tap. The
// original control can have disappeared (palette/page switch), so suppress
// that follow-up at document level, not merely on the original button.
let selectionTapGuard=null;
document.addEventListener('pointerdown',()=>{selectionTapGuard=null;},true);
function suppressSelectionFollowup(e,x=e.clientX,y=e.clientY){
 const g=selectionTapGuard;if(!g||!e.isTrusted||performance.now()>g.until||Math.hypot(x-g.x,y-g.y)>24)return false;
 selectionTapGuard=null;e.preventDefault();e.stopImmediatePropagation();return true;
}
document.addEventListener('click',e=>{if(suppressSelectionFollowup(e))return;if(selected&&selectionAllowed()&&(e.target===document.body||e.target===document.documentElement||e.target===strip)){dismissSelection();e.preventDefault();e.stopImmediatePropagation();}},true);
function bindSelectionTap(control){
 if(control.dataset.selectionTap)return;control.dataset.selectionTap='1';let press=null;
 control.addEventListener('pointerdown',e=>{press=e.pointerType==='touch'&&e.isPrimary&&e.button===0?{id:e.pointerId,x:e.clientX,y:e.clientY,t:performance.now()}:null;});
 control.addEventListener('pointermove',e=>{if(press&&Math.hypot(e.clientX-press.x,e.clientY-press.y)>10)press=null;});
 for(const type of ['pointercancel','pointerleave','lostpointercapture'])control.addEventListener(type,()=>press=null);
 control.addEventListener('pointerup',e=>{const a=press;press=null;if(!a||a.id!==e.pointerId||control.disabled||performance.now()-a.t>=500||Math.hypot(e.clientX-a.x,e.clientY-a.y)>10)return;
  selectionTapGuard={x:e.clientX,y:e.clientY,until:performance.now()+800};e.preventDefault();e.stopPropagation();control.click();
 });
}
const selectionActions=['copy-selection','lookup-selection','add-highlight','collect-quote','mark-color','add-note','remove-highlight'];
let markEditingId=null,markConfirmation=null;
function updateSelectionActions(){
 const edit=!!markEditingId;
 for(const id of ['copy-selection','lookup-selection','add-highlight','collect-quote'])$(id).hidden=edit;
 for(const id of ['mark-color','add-note','remove-highlight'])$(id).hidden=!edit;
 $('add-note').disabled=!edit;
}
let selectionPage=0,selectionPageCount=1;
function layoutSelectionActions(){
 const controls=selectionActions.map($).filter(b=>!b.hidden);
 // Keep 44px hit targets, reserve one for switching pages only when needed.
 const slots=Math.max(2,Math.floor((innerWidth-18)/44));
 const perPage=controls.length<=slots?controls.length:slots-1;
 selectionPageCount=Math.max(1,Math.ceil(controls.length/Math.max(1,perPage)));
 selectionPage=Math.min(selectionPage,selectionPageCount-1);
 const visible=new Set(controls.slice(selectionPage*perPage,(selectionPage+1)*perPage));
 for(const id of selectionActions)$(id).classList.toggle('selection-off-page',!visible.has($(id)));
 const more=$('selection-more');more.hidden=selectionPageCount===1;
 const last=selectionPage===selectionPageCount-1;
 more.setAttribute('aria-label',last?'返回常用操作':'更多操作');
 more.innerHTML=last?'<svg aria-hidden="true" viewBox="0 0 24 24" style="fill:none;stroke:currentColor;stroke-width:1.8"><path d="m14 6-6 6 6 6"/></svg>':'<svg aria-hidden="true" viewBox="0 0 24 24"><circle cx="5" cy="12" r="1.8"/><circle cx="12" cy="12" r="1.8"/><circle cx="19" cy="12" r="1.8"/></svg>';
}
$('selection-more').onclick=()=>{selectionPage=(selectionPage+1)%selectionPageCount;hideControlTip();scheduleSelectionTools();};
for(const id of ['selection-more']){bindControlTip($(id));bindSelectionTap($(id));}
for(const id of selectionActions.filter(id=>id!=='mark-color')){
 const button=$(id);
 bindControlTip(button);bindSelectionTap(button);
}
// Flow owns the selection range. Never expose a touch selection to WebView's
// native Selection/ActionMode. Rects and handles live in the parent, not book DOM.
const selectionLayer=$('flow-selection-layer'), selectionRects=$('flow-selection-rects');
const handles={start:$('flow-handle-start'),end:$('flow-handle-end')};
let activeRange=null,selectionDrag=null,selectionHold=null,selectionFrame=0;
function updateSelectionStyle(){
 try{
  const style=readSelectionStyle();
  selectionTools.style.backgroundColor=toolbarBackground(style);
  selectionTools.style.setProperty('--selection-icon-size',style.size+'px');
  selectionLayer.style.setProperty('--handle-opacity',String(style.handle/100));
 }catch(_){}
}
updateSelectionStyle();
window.portRefreshColorSettings=function(raw){const colors=String(raw).split(',');if(!validColors(colors))return false;const old=JSON.stringify(appearanceColors(appearance));PALETTES['shuheng-app']=colors;globalAppearance=readGlobalAppearance();bookAppearance=readBookAppearance();const next=bookAppearance||globalAppearance,changed=JSON.stringify(next)!==JSON.stringify(appearance);appearance=next;if(changed||old!==JSON.stringify(appearanceColors(appearance)))refreshAppearance();return true;};
window.addEventListener('storage',e=>{if(e.key===SELECTION_STYLE_KEY||e.key===null)updateSelectionStyle();if(e.key===APPEAR||e.key===BOOK_APPEAR){globalAppearance=readGlobalAppearance();bookAppearance=readBookAppearance();const next=bookAppearance||globalAppearance;if(JSON.stringify(next)!==JSON.stringify(appearance)){appearance=next;refreshAppearance();}}});
function selectionAllowed(){return (chrome.hidden||mainMenuOpen())&&!modalOpen()&&!overlay&&!inkSession&&!markConfirmation;}
function selectionEndpoint(entry,range,side){
 const r=range.cloneRange();r.collapse(side==='start');const rect=r.getBoundingClientRect(),f=entry.frame.getBoundingClientRect();
 return {x:f.left+rect.left,top:f.top+rect.top,bottom:f.top+rect.bottom,visible:rect.height>0&&f.top+rect.bottom>0&&f.top+rect.bottom<innerHeight&&rect.left>=0&&rect.left<=f.width&&f.left+rect.left>=0&&f.left+rect.left<=innerWidth};
}
function hideSelectionSurface(){selectionLayer.hidden=true;selectionTools.hidden=true;selectionRects.replaceChildren();}
function positionSelectionTools(){
 const entry=selected&&chapterEntry(selected.chapter),range=activeRange;
 if(!entry||!range||!selectionAllowed()||!entry.frame.contentDocument.body.contains(range.startContainer)||range.collapsed){hideSelectionSurface();return;}
 const frame=entry.frame.getBoundingClientRect(),frag=document.createDocumentFragment(),rects=[];
 for(const rect of range.getClientRects()){
  const l=Math.max(0,frame.left+rect.left,frame.left),r=Math.min(innerWidth,frame.left+rect.right,frame.right),t=Math.max(0,frame.top+rect.top,frame.top),b=Math.min(innerHeight,frame.top+rect.bottom,frame.bottom);
  if(r<=l||b<=t)continue;
  rects.push({left:l,right:r,top:t,bottom:b});
  const box=document.createElement('i');box.style.cssText=`left:${l}px;top:${t}px;width:${r-l}px;height:${b-t}px`;frag.append(box);
 }
 selectionRects.replaceChildren(frag);
 const start=selectionEndpoint(entry,range,'start'),end=selectionEndpoint(entry,range,'end');
 selectionLayer.hidden=!!markEditingId||(!selectionRects.childElementCount&&!start.visible&&!end.visible);
 for(const [side,point] of [['start',start],['end',end]]){
  const h=handles[side];h.hidden=!!markEditingId||!point.visible;
  h.style.left=(point.x-(side==='start'?32:12))+'px';h.style.top=(point.bottom-7)+'px';
 }
 // Keep the toolbar visible and stationary during a handle drag. The range and
 // handles still update on every frame; re-anchor once the drag ends.
 if(selectionDrag&&!selectionTools.hidden){hideControlTip();return;}
 if((!rects.length&&!start.visible&&!end.visible)||selectionHold){selectionTools.hidden=true;hideControlTip();return;}
 const point=end.visible?end:start;
 updateSelectionStyle();layoutSelectionActions();selectionTools.hidden=false;
 const width=selectionTools.offsetWidth,height=selectionTools.offsetHeight,edge=6;
 const top=Math.min(...rects.map(r=>r.top),point.top),bottom=Math.max(...rects.map(r=>r.bottom),point.bottom);
 const above=top-height-8,below=bottom+38;
 // Prefer a free area above the selection; keep the lower handles clear.
 const y=above>=edge?above:below+height<=innerHeight-edge?below:Math.max(edge,Math.min(innerHeight-height-edge,point.top-height-8));
 const center=rects.length?(Math.min(...rects.map(r=>r.left))+Math.max(...rects.map(r=>r.right)))/2:point.x;
 selectionTools.style.left=Math.max(edge,Math.min(innerWidth-width-edge,center-width/2))+'px';
 selectionTools.style.top=y+'px';
}
function scheduleSelectionTools(){
 if(!selected||selectionFrame)return;
 selectionFrame=requestAnimationFrame(()=>{selectionFrame=0;positionSelectionTools();});
}
function setSelectionRange(entry,range,editId=null){
 if(!entry?.ready||!entry.frame.isConnected||!selectionAllowed()||!range||range.collapsed)return false;
 const doc=entry.frame.contentDocument,chapter=spine[entry.index];
 const start=offsetOf(doc,range.startContainer,range.startOffset),end=offsetOf(doc,range.endContainer,range.endOffset),quote=range.toString();
 if(start===null||end===null||end<=start||end-start>4000||!quote.trim()||doc.body.textContent.slice(start,end)!==quote)return false;
 if(mainMenuOpen())setMenu(false);
 if(selected?.chapter!==chapter||selected.start!==start||selected.end!==end||markEditingId!==editId){selectionPage=0;showSelectionColors(false);}
 markEditingId=editId;
 resetStatsAnchor();activeRange=range.cloneRange();selected={chapter,start,end,quote};
 for(const id of ['add-highlight','copy-selection','collect-quote'])$(id).disabled=false;
 $('lookup-selection').disabled=!lookupTerm(quote);observeLookup(editId?'':quote);updateSelectionActions();refreshColorPicker();updateSelectionStyle();scheduleSelectionTools();return true;
}
// Accept accessibility/programmatic ranges, immediately detach the native selection.
function captureSelection(entry){
 const sel=entry.frame.contentDocument.getSelection();if(!sel||sel.isCollapsed||sel.rangeCount!==1)return;
 const range=sel.getRangeAt(0).cloneRange();sel.removeAllRanges();setSelectionRange(entry,range);
}
function clearSelection(){
 selected=null;activeRange=null;selectionDrag=null;selectionHold=null;selectionPage=0;markEditingId=null;hideSelectionSurface();
 showSelectionColors(false);
 for(const id of ['add-highlight','add-note','copy-selection','collect-quote','lookup-selection'])$(id).disabled=true;
 updateSelectionActions();observeLookup('');
}
function dismissSelection(){
 const doc=chapterEntry(selected?.chapter)?.frame.contentDocument;clearSelection();doc?.getSelection()?.removeAllRanges();
}
function selectionCaret(doc,x,y){
 const caret=doc.caretRangeFromPoint?.(x,y);const node=caret?.startContainer;
 if(node?.nodeType!==Node.TEXT_NODE||!node.length||!doc.body.contains(node)||node.parentElement.closest('script,style,rt,rp,svg,[data-flow-review]'))return null;
 return {node,offset:caret.startOffset};
}
function characterAt(doc,x,y){
 const c=selectionCaret(doc,x,y);if(!c)return null;const {node,offset}=c;
 // A caret lies between glyphs. Test the actual neighbouring glyph to avoid selecting a margin.
 for(const i of [offset,offset-1]){
  if(i<0||i>=node.length)continue;const r=doc.createRange();r.setStart(node,i);r.setEnd(node,i+1);
  if([...r.getClientRects()].some(b=>b.width>0&&x>=b.left-2&&x<=b.right+2&&y>=b.top-2&&y<=b.bottom+2))return {node,index:i};
 }
 return null;
}
function wordRange(doc,x,y){
 const hit=characterAt(doc,x,y);if(!hit)return null;const {node,index}=hit;
 const text=node.data;let lo=Math.max(0,index-128),hi=Math.min(text.length,index+129);
 if(lo&&/[\uDC00-\uDFFF]/.test(text[lo]))lo--;if(hi<text.length&&/[\uDC00-\uDFFF]/.test(text[hi]))hi++;
 const sample=text.slice(lo,hi),at=index-lo;let start=at,end=at+1;
 if(typeof Intl.Segmenter==='function'){
  const seg=new Intl.Segmenter(undefined,{granularity:'word'}).segment(sample).containing(at);
  if(seg){start=seg.index;end=start+seg.segment.length;if(!seg.isWordLike&&/^\s+$/.test(seg.segment))return null;}
 }else{
  const match=[...sample.matchAll(/[\p{Script=Han}\p{Script=Hiragana}\p{Script=Katakana}]|[\p{L}\p{M}\p{N}]+|[^\s]/gu)].find(m=>m.index<=at&&m.index+m[0].length>at);
  if(!match)return null;start=match.index;end=start+match[0].length;
 }
 const range=doc.createRange();range.setStart(node,lo+start);range.setEnd(node,lo+end);return range;
}
function bindCustomSelection(entry){
 const doc=entry.frame.contentDocument;let press=null,timer=0,blockClick=0;
 const stop=()=>{clearTimeout(timer);timer=0;press=null;};
 doc.addEventListener('selectstart',e=>e.preventDefault(),true);
 doc.addEventListener('contextmenu',e=>e.preventDefault(),true);
 doc.addEventListener('pointerdown',e=>{
  selectionTapGuard=null;stop();blockClick=0;if(!e.isPrimary||e.button!==0||!selectionAllowed()||e.target.closest?.('img,image,svg,button,input,textarea,select,[data-flow-review]'))return;
  press={id:e.pointerId,x:e.clientX,y:e.clientY};
  timer=setTimeout(()=>{
   if(!press||!entry.frame.isConnected||!selectionAllowed())return;
   const r=wordRange(doc,press.x,press.y);if(r&&setSelectionRange(entry,r)){selectionHold={entry,id:press.id};blockClick=performance.now()+1500;}
  },440);
 },{passive:true});
 doc.addEventListener('pointermove',e=>{if(press&&(press.id!==e.pointerId||Math.hypot(e.clientX-press.x,e.clientY-press.y)>10)){stop();if(mainMenuOpen())setMenu(false);}},{passive:true});
 doc.addEventListener('touchmove',e=>{if(selectionHold?.entry===entry&&e.cancelable)e.preventDefault();},{capture:true,passive:false});
 const finish=()=>{stop();if(selectionHold?.entry===entry){selectionHold=null;blockClick=performance.now()+900;scheduleSelectionTools();}};
 for(const type of ['pointerup','pointercancel','touchcancel','touchend','dragstart'])doc.addEventListener(type,finish,{passive:true});
 doc.addEventListener('click',e=>{
  const frame=entry.frame.getBoundingClientRect();if(suppressSelectionFollowup(e,frame.left+e.clientX,frame.top+e.clientY))return;
  if(performance.now()<blockClick){e.preventDefault();e.stopImmediatePropagation();blockClick=0;return;}
  if(mainMenuOpen()){setMenu(false);e.preventDefault();e.stopImmediatePropagation();return;}
  const mark=e.target.closest?.('mark[data-flow-mark]');
  if(mark&&selectionAllowed()){
   const item=records.items.find(x=>x.id===mark.dataset.flowMark&&x.chapter===spine[entry.index]);
   if(item&&openMarkActions(item)){e.preventDefault();e.stopImmediatePropagation();return;}
  }
  if(selected&&selectionAllowed()){dismissSelection();e.preventDefault();e.stopImmediatePropagation();}
 },true);
 // Mouse double-click also uses the app's selection, without native handles.
 doc.addEventListener('dblclick',e=>{if(e.target.closest?.('img,image,svg,button,[data-flow-review]'))return;const r=wordRange(doc,e.clientX,e.clientY);if(r&&setSelectionRange(entry,r))e.preventDefault();},true);
}
function dragSelection(e){
 const drag=selectionDrag;if(!drag||drag.id!==e.pointerId||!activeRange)return;
 const {entry,side}=drag,doc=entry.frame.contentDocument,f=entry.frame.getBoundingClientRect();
 const x=Math.max(0,Math.min(f.width-1,drag.x+e.clientX-drag.px-f.left));
 const y=Math.max(0,Math.min(f.height-1,drag.y+e.clientY-drag.py-f.top));
 const c=selectionCaret(doc,x,y);if(!c)return;
 // Clone the fixed original boundary; avoid collapse or moving across the other handle.
 const r=activeRange.cloneRange();if(side==='start')r.setStart(c.node,c.offset);else r.setEnd(c.node,c.offset);
 if(r.collapsed)return;setSelectionRange(entry,r);
}
for(const [side,handle] of Object.entries(handles)){
 handle.addEventListener('pointerdown',e=>{
  if(!e.isPrimary||e.button!==0||!selected||!activeRange)return;
  const entry=chapterEntry(selected.chapter);if(!entry)return;
  e.preventDefault();e.stopPropagation();const point=selectionEndpoint(entry,activeRange,side);
  selectionDrag={entry,side,id:e.pointerId,px:e.clientX,py:e.clientY,x:point.x,y:(point.top+point.bottom)/2};
  handle.setPointerCapture(e.pointerId);hideControlTip();
 });
 handle.addEventListener('pointermove',e=>{if(selectionDrag?.id!==e.pointerId)return;e.preventDefault();dragSelection(e);});
 const finish=e=>{if(selectionDrag?.id!==e.pointerId)return;selectionDrag=null;scheduleSelectionTools();};
 for(const type of ['pointerup','pointercancel','lostpointercapture'])handle.addEventListener(type,finish);
 handle.addEventListener('contextmenu',e=>e.preventDefault());
 handle.addEventListener('click',e=>{e.preventDefault();e.stopPropagation();});
}
function selectedHighlight(){
 if(!selected)return null;
 return records.items.find(item=>(item.kind==='highlight'||item.kind==='note')&&item.chapter===selected.chapter&&item.start<=selected.start&&item.end>=selected.end);
}
function openMarkActions(item){
 const entry=chapterEntry(item.chapter),doc=entry?.frame.contentDocument;
 const range=doc&&rangeAt(doc,item.start,item.end);
 if(!range||range.toString()!==item.quote)return false;
 return setSelectionRange(entry,range,item.id);
}
function changeSelectedHighlight(item,replacement){
 const items=replacement?records.items.map(x=>x.id===item.id?replacement:x):records.items.filter(x=>x.id!==item.id);
 if(!commit({...records,items}))return false;
 dismissSelection();
 const entry=chapterEntry(item.chapter);
 if(entry)applyMarks(entry);
 return true;
}
function applyMarks(e){const doc=e.frame.contentDocument;if(!doc?.body)return;if(statsAnchor?.entry===e)resetStatsAnchor();for(const mark of doc.querySelectorAll('mark[data-flow-mark]'))mark.replaceWith(...mark.childNodes);doc.body.normalize();const candidates=records.items.filter(x=>x.chapter===spine[e.index]&&(x.kind==='note'||x.kind==='highlight'));if(!candidates.length&&selected?.chapter!==spine[e.index])return;const all=doc.body.textContent;const items=candidates.filter(x=>Number.isInteger(x.start)&&Number.isInteger(x.end)&&x.start>=0&&x.end>x.start&&x.end<=all.length&&all.slice(x.start,x.end)===x.quote);const nodes=items.length?textNodes(doc):[];for(const x of items.sort((a,b)=>b.start-a.start)){let lo=0,hi=nodes.length;while(lo<hi){const m=(lo+hi)>>>1;if(nodes[m].start<x.end)lo=m+1;else hi=m;}for(let i=lo-1;i>=0&&nodes[i].end>x.start;i--){const {n,start,end}=nodes[i];const a=Math.max(start,x.start),b=Math.min(end,x.end);if(b<=a||!n.parentNode||n.parentElement?.closest('math'))continue;const part=n.splitText(a-start);part.splitText(b-a);const mark=doc.createElement('mark');mark.dataset.flowMark=x.id;mark.style.cssText='background:'+markShade(x.color)+'!important;color:inherit!important;';part.replaceWith(mark);mark.append(part);}}readableMarks(doc);if(selected?.chapter===spine[e.index]){activeRange=rangeAt(doc,selected.start,selected.end);if(!activeRange||activeRange.toString()!==selected.quote)clearSelection();else scheduleSelectionTools();}}
function readingEntry(){return frames.find(x=>x.ready&&x.frame.getBoundingClientRect().bottom>8&&x.frame.getBoundingClientRect().top<innerHeight)||frames.find(x=>x.ready&&visible(x));}
function positionNow(){const e=readingEntry();if(!e)return null;const doc=e.frame.contentDocument,r=e.frame.getBoundingClientRect(),y=Math.max(1,8+barHeight('header')-r.top),ratio=paged()?pageNumber(e)/Math.max(1,pageCount(e)-1):Math.max(0,Math.min(1,y/Math.max(1,r.height)));let offset=null,quote='';
 // A caret in blank margin can snap to distant text. Accept only a glyph
 // genuinely near the sampling line; otherwise keep the geometric fallback.
 try{const all=doc.body.textContent;for(const dy of (paged()?[0,12,24,48,72,96,120,160,200,240,300,400,500]:[0,12,24])){if(y+dy>=r.height)break;for(const x of (paged()?(pageRtl(doc)?[r.width-parseFloat(doc.defaultView.getComputedStyle(doc.body).paddingRight)-2,r.width-parseFloat(doc.defaultView.getComputedStyle(doc.body).paddingRight)-24,Math.round(r.width*3/4),Math.round(r.width/2),24]:[parseFloat(doc.defaultView.getComputedStyle(doc.body).paddingLeft)+2,parseFloat(doc.defaultView.getComputedStyle(doc.body).paddingLeft)+24,Math.round(r.width/4),Math.round(r.width/2),Math.max(1,r.width-24)]):[24,Math.round(r.width/2),Math.max(1,r.width-24)])){const c=doc.caretRangeFromPoint(x,y+dy),n=c&&offsetOf(doc,c.startContainer,c.startOffset);if(!Number.isInteger(n)||n>=all.length)continue;const q=all.slice(n,n+40),rect=rangeAt(doc,n,n+1)?.getBoundingClientRect();if(!q.trim()||!rect?.height||rect.bottom<y+dy-6||rect.top>y+dy+6||(paged()&&(rect.left>x+18||rect.right<x-18||rect.right<=0||rect.left>=r.width)))continue;offset=n;quote=q;break;}if(offset!==null)break;}}catch(_){}return {chapter:spine[e.index],offset,quote,ratio};}
// A viewport change is a layout transaction, not a reading gesture.
// Keep the original text anchor through a burst of resizes, including the
// observer/colour/font passes. Never persist intermediate layout scrolls.
let viewportAnchor=null,viewportWidth=innerWidth,viewportHeight=innerHeight,viewportAnchorY=0;
let viewportPinned=false,viewportResizeActive=false,viewportResizeTimer=0,viewportResizeSerial=0;
function viewportChanging(){return viewportResizeActive||viewportWidth!==innerWidth||viewportHeight!==innerHeight;}
function currentViewportPosition(){
 return viewportPinned&&viewportAnchor&&Math.abs(scrollY-viewportAnchorY)<2?viewportAnchor:positionNow();
}
function cancelViewportResize(){
 clearTimeout(viewportResizeTimer);++viewportResizeSerial;viewportResizeActive=false;viewportPinned=false;viewportAnchor=null;
 viewportWidth=innerWidth;viewportHeight=innerHeight;
}
// Called before native divider weights change; catches a scroll that has not
// yet reached the ordinary 450ms position-save debounce.
window.portCaptureViewportAnchor=()=>{
 if(busy||restoring||inkSession||!spine)return false;
 if(viewportChanging())return !!viewportAnchor;
 stopAuto();const p=currentViewportPosition();if(!p)return false;
 viewportAnchor=p;viewportAnchorY=scrollY;viewportPinned=true;
 savePosition();return true;
};
function savePosition(){
 clearTimeout(timer);
 if(busy||restoring||!spine||viewportChanging())return false;
 const p=currentViewportPosition();
 if(!p)return false;
 viewportAnchor=p;viewportAnchorY=scrollY;
 if(!storageOK||!key)return false;
 const old=records.position;
 if(old&&old.chapter===p.chapter&&old.offset===p.offset&&old.quote===p.quote&&Math.abs(old.ratio-p.ratio)<.0001)return true;
 return commit({...records,position:p},true);
}
window.portFlowFlushPosition=savePosition;
window.portBeginSessionSwitch=()=>{
 if(busy||restoring||modalOpen()||inkSession||overlay||!chrome.hidden||!saveSummary())return 'blocked';
 stopAuto();return savePosition()?'ready':'blocked';
};
// Only the native reference-pane close path uses this gate. A plain main
// menu has no unsaved editor state; other panels still require explicit exit.
window.portPrepareReferenceExit=()=>{
 if(inkSession)return 'ink';
 if(overlay||modalOpen()||(!chrome.hidden&&!mainMenuOpen()))return 'panel';
 if(!saveSummary())return 'storage';
 if(mainMenuOpen())setMenu(false);
 stopAuto();
 if(busy||restoring||!spine||viewportChanging())return 'loading';
 if(!storageOK||!key)return 'storage';
 if(!readingEntry())return 'anchor';
 return savePosition()?'ready':'storage';
};
// Lightweight structural alignment, with a user-selected anchor. The coordinates
// describe logical chapters and paragraph progress, not screen pixels.
function splitSyncReady(){return !!(window.portSplitReading&&spine&&readingEntry()&&!busy&&!restoring&&!turningPage&&!viewportChanging()&&!document.hidden&&chrome.hidden&&!modalOpen()&&!overlay&&!inkSession&&!selected&&!auto&&!gate);}
let syncGroups=null,syncGroupOrdinals=null;
const syncParagraphCache=new WeakMap();
function structuralGroups(){if(!syncGroups){syncGroups=[];syncGroupOrdinals=new Map();for(let i=0;i<spine.length;){const g=logicalGroup(i);syncGroupOrdinals.set(g.start,syncGroups.length);syncGroups.push(g);i=g.end+1;}}return syncGroups;}
function syncSpans(doc){const size=doc.body.textContent.length,old=syncParagraphCache.get(doc);if(old?.size===size)return old.spans;const spans=[];let last=null;
 for(const item of textNodes(doc)){if(!item.n.data.trim())continue;const block=item.n.parentElement?.closest('p,li,dt,dd,blockquote,pre,h1,h2,h3,h4,h5,h6,div,section,article,body')||doc.body;if(last&&last.block===block)last.end=item.end;else{last={block,start:item.start,end:item.end};spans.push(last);}}
 syncParagraphCache.set(doc,{size,spans});return spans;}
function syncPart(doc,offset,fallback){const spans=syncSpans(doc);if(!Number.isInteger(offset)||!spans.length)return Math.max(0,Math.min(.999999,Number(fallback)||0));let lo=0,hi=spans.length;while(lo<hi){const m=(lo+hi)>>>1;if(spans[m].start<=offset)lo=m+1;else hi=m;}const i=Math.max(0,lo-1),p=spans[i];return Math.max(0,Math.min(.999999,(i+Math.max(0,Math.min(.999999,(offset-p.start)/Math.max(1,p.end-p.start))))/spans.length));}
function syncOffset(doc,part){const spans=syncSpans(doc);if(!spans.length)return null;const v=Math.max(0,Math.min(.999999,part))*spans.length,i=Math.min(spans.length-1,Math.floor(v)),p=spans[i];return Math.min(p.end-1,p.start+Math.floor((v-i)*Math.max(1,p.end-p.start)));}
function syncSectionWeights(g){const weights=[];let total=0;for(let i=g.start;i<=g.end;i++){const n=Number(manifest?.files?.[spine[i]]?.length);const w=Number.isFinite(n)&&n>0?n:1;weights.push(w);total+=w;}return {weights,total};}
// Capture the actual viewport, including line/page rounding, rather than a
// previously pinned text offset. Paired viewports can be restored exactly.
function syncLayoutKey(e){const doc=e.frame.contentDocument,r=e.frame.getBoundingClientRect();let h=2166136261;for(const ch of JSON.stringify(appearance))h=Math.imul(h^ch.charCodeAt(0),16777619);return [mode,innerWidth,innerHeight,Math.round(r.height),paged()?pageCount(e):0,h>>>0,doc.body.textContent.length].join(':');}
window.portSplitSyncState=()=>{if(!splitSyncReady())return null;const e=readingEntry(),p=positionNow();if(!p||p.chapter!==spine[e.index])return null;const groups=structuralGroups(),g=logicalGroup(e.index),{weights,total}=syncSectionWeights(g);const part=syncPart(e.frame.contentDocument,p.offset,p.ratio),i=e.index-g.start,prefix=weights.slice(0,i).reduce((a,b)=>a+b,0);return {group:syncGroupOrdinals.get(g.start),progress:Math.min(.999999,(prefix+weights[i]*part)/total),count:groups.length,chapter:p.chapter,offset:p.offset,quote:p.quote,ratio:p.ratio,width:innerWidth,height:innerHeight,layout:syncLayoutKey(e),page:paged()?pageNumber(e):-1,localY:-e.frame.getBoundingClientRect().top};};
// Scope selection uses the same logical groups as structural coordinates.
window.portSplitSyncCatalog=()=>{const state=window.portSplitSyncState();if(!state)return null;return {state,chapters:structuralGroups().map((g,i)=>({index:i,title:g.title||spine[g.start]||String(i+1)}))};};
let splitSyncToken=0,splitSyncResult=null;
window.portSplitSyncCancel=()=>{++splitSyncToken;splitSyncResult=null;};
window.portSplitSyncTo=async (coordinate,snapshot=null,token=null)=>{if(!splitSyncReady()||!Number.isFinite(coordinate)||coordinate<0)return false;const groups=structuralGroups(),g=groups[Math.floor(coordinate)];if(!g)return false;const {weights,total}=syncSectionWeights(g);let rem=(coordinate-Math.floor(coordinate))*total,i=0;while(i<weights.length-1&&rem>=weights[i])rem-=weights[i++];let index=g.start+i;const part=Math.max(0,Math.min(.999999,rem/weights[i]));
 if(snapshot&&snapshot.count===groups.length){const k=spineIndex(snapshot.chapter);if(k>=g.start&&k<=g.end)index=k;else snapshot=null;}else snapshot=null;
 const active=()=>token===null||token===splitSyncToken;
 const e0=chapterEntry(spine[index]);if(!e0?.ready){const expected=navigationSerial+1;await go(index,'',true);if(expected!==navigationSerial||!active()||!splitSyncReady())return false;}
 const e=chapterEntry(spine[index]);if(!e?.ready||!active())return false;const doc=e.frame.contentDocument;
 if(doc.fonts?.status==='loading')await Promise.race([doc.fonts.ready,new Promise(r=>setTimeout(r,600))]);
 if(!active()||!splitSyncReady()||!e.frame.isConnected)return false;
 const text=doc.body.textContent,exact=snapshot&&snapshot.layout===syncLayoutKey(e),offset=snapshot&&Number.isInteger(snapshot.offset)&&snapshot.quote&&text.slice(snapshot.offset,snapshot.offset+snapshot.quote.length)===snapshot.quote?snapshot.offset:syncOffset(doc,part);
 resetStatsAnchor();if(mode==='confirm')resetGate(index);viewportPinned=false;
 if(exact&&paged()&&Number.isInteger(snapshot.page)&&snapshot.page>=0&&snapshot.page<pageCount(e)){setPage(e,snapshot.page);clampTo(scrollY+e.frame.getBoundingClientRect().top);}
 else if(exact&&!paged()&&Number.isFinite(snapshot.localY)){let y=scrollY+e.frame.getBoundingClientRect().top+snapshot.localY;if(mode==='confirm'){const b=bounds(index);if(b)y=Math.max(b.lo,Math.min(b.hi,y));}clampTo(y);}
 else if(paged()){if(!pageLocate(e,offset,part))return false;}
 else{const rect=Number.isInteger(offset)?rangeAt(doc,offset,Math.min(text.length,offset+1))?.getBoundingClientRect():null;scrollToTextTop(e,rect?.height?rect.top:part*e.frame.getBoundingClientRect().height);}
 lastY=scrollY;schedule();queuePosition();return true;};
// evaluateJavascript does not await Promises: explicitly acknowledge the
// actual landing. Stale requests may not publish or perform late positioning.
window.portSplitSyncApply=(id,coordinate,snapshot)=>{const token=++splitSyncToken;splitSyncResult={id,pending:true};(async()=>{try{const ok=await window.portSplitSyncTo(coordinate,snapshot,token);if(token!==splitSyncToken)return;await new Promise(r=>requestAnimationFrame(()=>requestAnimationFrame(r)));if(token!==splitSyncToken)return;splitSyncResult={id,pending:false,state:ok?window.portSplitSyncState():null};}catch(_){if(token===splitSyncToken)splitSyncResult={id,pending:false,state:null};}})();return true;};
window.portSplitSyncResult=id=>splitSyncResult?.id===id?splitSyncResult:null;
function queuePosition(){clearTimeout(timer);if(!busy&&!restoring&&!viewportChanging())timer=setTimeout(savePosition,450);}
let navigationSerial=0;
function recordNavigation(previous){
 if(!previous)return;
 const current=positionNow();
 if(!current)return;
 history.record(previous,true);history.record(current,false);
}
async function locate(p,replay=false){
 const previous=replay?null:positionNow(),i=spineIndex(p.chapter);
 if(i<0){recordStatus('原章节不可用');return false;}
 const serial=navigationSerial+1;
 restoring=true;clearTimeout(timer);
 let success=false;
 try{
  await go(i,'',true);
  if(serial!==navigationSerial)return false;
  const e=chapterEntry(p.chapter);
  if(!e){recordStatus('章节加载失败');return false;}
  const doc=e.frame.contentDocument,offset=p.offset??p.start,quote=p.quote||'';
  const text=doc.body.textContent;
  const matches=Number.isInteger(offset)&&quote&&text.slice(offset,offset+quote.length)===quote&&
   (p.kind!=='quotation'||(quoteContext(text,offset,offset+quote.length).before===p.before&&quoteContext(text,offset,offset+quote.length).after===p.after));
  const textTop=()=>{
   if(!matches)return null;
   const range=rangeAt(doc,offset,Math.min(text.length,offset+1));
   const rect=range?.getBoundingClientRect();
   return rect?.height?rect.top:null;
  };
  const fallbackTop=()=> (Number(p.ratio)||0)*e.frame.getBoundingClientRect().height;
  const top=textTop();
  if(top===null&&p.kind&&p.kind!=='bookmark'&&p.kind!=='ink'){
   recordStatus('原文位置无法核实');return false;
  }
  if(paged()){pageLocate(e,matches?offset:null,p.ratio);if(matches){viewportAnchor={chapter:p.chapter,offset,quote:text.slice(offset,offset+40),ratio:pageNumber(e)/Math.max(1,pageCount(e)-1)};viewportAnchorY=scrollY;viewportPinned=true;}}else scrollToTextTop(e,top??fallbackTop());refreshRunning();schedule();
  reanchorAfterFontLoad(e,()=>{
   if(paged())pageLocate(e,matches?offset:null,p.ratio);else scrollToTextTop(e,textTop()??fallbackTop());
   return true;
  });
  if(p.kind==='ink'&&!inkGeometry(e,p))recordStatus('已定位：排版不同，笔迹暂不显示');
  success=true;
  return true;
 }finally{
  if(serial===navigationSerial){
   restoring=false;
   if(success){savePosition();recordNavigation(previous);}
  }
 }
}
function addRecord(kind,a,note=''){if(!a){recordStatus('请先选中文字');return false;}if(records.items.length>=500){recordStatus('本书记录数量已达上限');return false;}if(kind!=='bookmark'){const e=chapterEntry(a.chapter);if(!e||e.frame.contentDocument.body.textContent.slice(a.start,a.end)!==a.quote){recordStatus('选区已失效，请重新选择');return false;}if(records.items.some(x=>(x.kind==='note'||x.kind==='highlight')&&x.chapter===a.chapter&&x.start<a.end&&a.start<x.end)){recordStatus('暂不支持重叠高亮，请编辑已有记录');return false;}}const item={...a,kind,note,...(kind==='bookmark'?{}:{color:nextHighlightColor()}),id:Date.now().toString(36)+'-'+Math.random().toString(36).slice(2,12),created:Date.now()};if(!commit({...records,items:[...records.items,item]}))return false;if(kind!=='bookmark')dismissSelection();frames.forEach(e=>{if(e.ready)applyMarks(e);});return true;}
let bookmarkOnly=false,reviewGroup=null,reviewTab='highlights',summaryTimer=0,summaryDirty=false;
const summaryText=$('chapter-summary'),summaryStatus=$('summary-status');
function groupItems(g){return records.items.filter(x=>{const i=spineIndex(x.chapter);return i>=g.start&&i<=g.end;});}
function summaryItem(g){return records.items.find(x=>x.kind==='summary'&&x.chapter===g.key);}
function saveSummary(){clearTimeout(summaryTimer);if(!reviewGroup||!summaryDirty)return true;
 const note=summaryText.value.slice(0,8000),old=summaryItem(reviewGroup);let items=records.items;
 if(note.trim()){if(!old&&items.length>=500){summaryStatus.textContent='保存失败：本书记录数量已达上限';$('summary-discard').hidden=false;return false;}const item=old?{...old,note,updated:Date.now()}:{kind:'summary',chapter:reviewGroup.key,note,id:Date.now().toString(36)+'-'+Math.random().toString(36).slice(2,12),created:Date.now(),updated:Date.now()};items=old?items.map(x=>x.id===old.id?item:x):[...items,item];}else if(old)items=items.filter(x=>x.id!==old.id);
 if(items!==records.items&&!commit({...records,items})){summaryStatus.textContent=$('record-status').textContent;$('summary-discard').hidden=false;return false;}summaryDirty=false;$('summary-discard').hidden=true;summaryStatus.textContent='';return true;
}
function resetReview(){bookmarkOnly=false;$('show-records').hidden=true;$('review-current').hidden=false;$('menu-bookmark-add').hidden=true;iconControl($('export-notes'),'export','导出本书笔记');$('export-status').textContent='';clearTimeout(summaryTimer);reviewGroup=null;summaryDirty=false;summaryText.value='';summaryStatus.textContent='';$('summary-discard').hidden=true;$('review-tabs').hidden=true;$('summary-editor').hidden=true;$('record-list').hidden=false;$('records-title').textContent='本书记录';$('review-scope').textContent='';}
function showReviewTab(tab){if(!reviewGroup||!saveSummary())return;reviewTab=tab;$('record-editor').hidden=true;editing=null;for(const b of $('review-tabs').querySelectorAll('button'))b.setAttribute('aria-pressed',String(b.dataset.tab===tab));$('summary-editor').hidden=tab!=='summary';$('record-list').hidden=tab==='summary';if(tab==='summary'){summaryText.value=summaryItem(reviewGroup)?.note||'';summaryStatus.textContent='';}renderRecords();}
function openReview(g,tab='highlights'){if(!g||!saveSummary())return;resetStatsAnchor();setMenu(false);dismissSelection();resetReview();$('show-records').hidden=false;$('review-current').hidden=true;reviewGroup=g;iconControl($('export-notes'),'export','导出本章笔记');$('records-title').textContent=g.title;$('review-scope').textContent=g.targets>1?'同一文件的目录项合并回顾':'';$('records-panel').hidden=false;$('record-editor').hidden=true;editing=null;$('review-tabs').hidden=false;showReviewTab(tab);recordsBody.scrollTop=0;}
function renderRecords(){const list=$('record-list');list.replaceChildren();let items=bookmarkOnly?records.items.filter(x=>x.kind==='bookmark'):records.items;
 if(reviewGroup){const scoped=groupItems(reviewGroup),highs=scoped.filter(x=>x.kind==='highlight'||x.kind==='note'),notes=scoped.filter(x=>x.kind==='ink'||(x.kind==='note'||x.kind==='highlight')&&x.note?.trim());$('review-highlights').textContent=`高亮 ${highs.length}`;$('review-notes').textContent=`笔记 ${notes.length}`;items=reviewTab==='notes'?notes:highs;}
 const sorted=items.slice().sort((a,b)=>spineIndex(a.chapter)-spineIndex(b.chapter)||((a.start??a.offset??0)-(b.start??b.offset??0)));
 if(!sorted.length){const empty=document.createElement('p');empty.textContent=reviewGroup?(reviewTab==='notes'?'本章暂无笔记':'本章暂无高亮'):bookmarkOnly?'暂无书签':'暂无记录';list.append(empty);return;}
 for(const item of sorted){const row=document.createElement('section'),text=document.createElement('div'),actions=document.createElement('div'),group=groupForIndex[spineIndex(item.chapter)];text.textContent=item.kind==='summary'?`本章小结：${group?.title||item.chapter}\n${item.note||''}`:`${item.kind==='ink'?'手写批注':item.kind==='bookmark'?'书签':item.kind==='note'?'笔记':'高亮'}：第 ${spineIndex(item.chapter)+1} 节\n${item.quote||''}${item.note?'\n'+item.note:''}`;text.style.whiteSpace='pre-wrap';row.append(text,actions);const btn=(label,fn)=>{const b=document.createElement('button');iconControl(b,{'编辑小结':'edit','定位':'locate','编辑笔记':'edit','删除':'trash'}[label],label);b.onclick=fn;actions.append(b);};if(item.kind==='summary'){btn('编辑小结',()=>openReview(group,'summary'));}else{btn('定位',async()=>{if(closeRecords())await locate(item);});if(item.kind!=='bookmark'&&item.kind!=='ink'){btn('编辑笔记',()=>openEditor(item));const colors=document.createElement('div');colors.className='record-color-row';for(const c of Object.keys(COLORS))colors.append(colorButton(c,item.color||'yellow',()=>{if(commit({...records,items:records.items.map(x=>x.id===item.id?{...x,color:c}:x)})){frames.forEach(e=>{if(e.ready)applyMarks(e);});renderRecords();}}));actions.append(colors);}}btn('删除',()=>{if(!saveSummary())return;if(commit({...records,items:records.items.filter(x=>x.id!==item.id)})){if(item.kind!=='summary')frames.forEach(e=>{if(e.ready){applyMarks(e);renderInk(e);}});renderRecords();}});list.append(row);}}
function openEditor(item){editing=item;$('record-editor').hidden=false;$('record-note').value=item.note||'';$('record-note').focus();}
function closeRecords(){if(!saveSummary())return false;$('records-panel').hidden=true;$('record-editor').hidden=true;editing=null;resetReview();return true;}
window.portFlowCloseRecords=()=>{if($('records-panel').hidden)return false;if(!$('record-editor').hidden){$('record-note').blur();$('record-editor').hidden=true;editing=null;return true;}closeRecords();return true;};
function openBookmarks(){
 if(!spine?.length||modalOpen()||!saveSummary())return;
 resetReview();bookmarkOnly=true;$('review-current').hidden=true;$('records-title').textContent='书签';$('menu-bookmark-add').hidden=false;$('records-panel').hidden=false;renderRecords();recordsBody.scrollTop=0;
}$('menu-bookmark-add').onclick=()=>{if(addRecord('bookmark',positionNow()))renderRecords();};
function openBookRecords(){
 if(!spine?.length||!$('search-panel').hidden||!saveSummary())return;
 resetReview();$('records-panel').hidden=false;$('record-editor').hidden=true;editing=null;renderRecords();recordsBody.scrollTop=0;
}
const recordsBody=mountSecondaryPanel('records-panel','本书记录',closeRecords,'records-title','close-records');
$('show-records').onclick=openBookRecords;
$('review-current').onclick=()=>{const e=readingEntry();if(e)openReview(logicalGroup(e.index));};
for(const b of $('review-tabs').querySelectorAll('button'))b.onclick=()=>showReviewTab(b.dataset.tab);
summaryText.addEventListener('input',()=>{summaryDirty=true;summaryStatus.textContent='正在保存…';clearTimeout(summaryTimer);summaryTimer=setTimeout(saveSummary,500);});summaryText.addEventListener('blur',saveSummary);$('summary-save').onclick=saveSummary;
$('summary-discard').onclick=()=>{clearTimeout(summaryTimer);summaryDirty=false;summaryText.value=summaryItem(reviewGroup)?.note||'';summaryStatus.textContent='已恢复上次保存的小结';$('summary-discard').hidden=true;};
window.addEventListener('pagehide',saveSummary);document.addEventListener('visibilitychange',()=>{if(document.hidden)saveSummary();});
$('add-highlight').onclick=()=>{
 const highlight=selectedHighlight();
 if(highlight)openMarkActions(highlight);
 else addRecord('highlight',selected);
};
function closeMarkConfirmation(){if(!markConfirmation)return false;markConfirmation.remove();markConfirmation=null;return true;}
function confirmMarkRemoval(item){
 closeMarkConfirmation();const layer=document.createElement('div');layer.className='sh-mark-confirm';layer.setAttribute('role','dialog');layer.setAttribute('aria-modal','true');layer.setAttribute('aria-label','取消高亮');
 const card=document.createElement('section'),title=document.createElement('strong'),message=document.createElement('p'),actions=document.createElement('div');
 title.textContent='取消高亮';message.textContent='同时删除该高亮的批注？';actions.className='sh-mark-confirm-actions';
 for(const [label,run] of [['取消',closeMarkConfirmation],['确定',()=>{closeMarkConfirmation();changeSelectedHighlight(item,null);}]]){const b=document.createElement('button');b.type='button';b.textContent=label;b.onclick=run;actions.append(b);}
 card.append(title,message,actions);layer.append(card);layer.onclick=e=>{e.stopPropagation();if(e.target===layer)closeMarkConfirmation();};document.body.append(layer);markConfirmation=layer;actions.firstChild.focus();
}
$('remove-highlight').onclick=()=>{const highlight=selectedHighlight();if(!highlight)return;if(highlight.note?.trim())confirmMarkRemoval(highlight);else changeSelectedHighlight(highlight,null);};
// The native host calls this single entry point for both reader panes.
window.portReaderBack=()=>{if(window.PortReaderPalette.closeChoice()||closeMarkConfirmation()||window.portFlowCloseFootnote()||window.portFlowCloseInk()||window.portFlowCloseImage()||window.portFlowCloseRecords()||window.portCloseSearch()||closeMenu())return true;savePosition();return false;};
$('add-note').onclick=()=>{if(!selected||!saveSummary())return;const draft=selectedHighlight()||{...selected,kind:'note'};dismissSelection();resetReview();$('records-panel').hidden=false;renderRecords();openEditor(draft);};
$('record-cancel').onclick=()=>{$('record-editor').hidden=true;editing=null;};
$('record-save').onclick=()=>{if(!editing)return;const note=$('record-note').value.slice(0,8000);let ok;if(editing.id){ok=commit({...records,items:records.items.map(x=>x.id===editing.id?{...x,note,kind:note?'note':'highlight'}:x)});}else ok=addRecord('note',editing,note);if(ok){editing=null;$('record-editor').hidden=true;renderRecords();}};

// Human-readable export: group by the same TOC ranges as the chapter review.
// Build a snapshot only from committed records, never from a silently discarded draft.
function exportNotes(){
 const status=$('export-status');status.textContent='';
 if(!spine||!storageOK){status.textContent='记录不可用，无法导出';return false;}
 if(editing){status.textContent='请先保存或取消正在编辑的笔记';return false;}
 if(!saveSummary()){status.textContent='请先保存本章小结';return false;}
 if(window.portExportText){status.textContent='上一次导出正在处理';return false;}
 const scope=reviewGroup, items=scope?groupItems(scope):records.items;
 if(!items.length){status.textContent='没有可导出的记录';return false;}
 const title=String(meta?.title||'未命名书籍');
 const groups=new Map(),unknown=[];
 for(const item of items){const g=groupForIndex[spineIndex(item.chapter)];if(g){if(!groups.has(g))groups.set(g,[]);groups.get(g).push(item);}else unknown.push(item);}
 const lines=[title,'书衡读书笔记'+(scope?'（'+scope.title+'）':''),'导出时间：'+new Date().toISOString(),'共 '+items.length+' 条记录',''];
 const sort=(a,b)=>spineIndex(a.chapter)-spineIndex(b.chapter)||(a.start??a.offset??0)-(b.start??b.offset??0)||a.created-b.created;
 function emit(group,rows){lines.push('━━━━━━━━ '+group+' ━━━━━━━━','');
  for(const item of rows.filter(x=>x.kind==='summary'))lines.push('【本章小结】',item.note||'','');
  for(const item of rows.filter(x=>x.kind!=='summary').sort(sort)){
   const index=spineIndex(item.chapter),where=index<0?'原章节：'+item.chapter:'第 '+(index+1)+' 节';
   const label=item.kind==='ink'?'手写批注':item.kind==='bookmark'?'书签':item.kind==='note'?'笔记':'高亮';
   const color=item.kind==='bookmark'||item.kind==='ink'?'': '，'+(owns(COLORS,item.color)?COLORS[item.color]:COLORS.yellow)[2];
   lines.push('【'+label+color+'】'+where);
   if(item.quote)lines.push('原文：'+item.quote);if(item.kind==='ink')lines.push('手写笔迹（TXT 不包含图形；ZIP 备份保留笔迹）');
   if(item.note)lines.push('笔记：'+item.note);
   lines.push('');
  }
 }
 for(const [g,rows] of [...groups].sort((a,b)=>a[0].start-b[0].start))emit(g.title,rows);
 if(unknown.length)emit('未能识别原章节的记录',unknown);
 const text=lines.join('\n');
 if(text.length>2000000){status.textContent='导出内容超过容量限制';return false;}
 window.portExportText=text;window.portExportName=(title+(scope?' - '+scope.title:'')+' - 读书笔记').slice(0,130)+'.txt';window.portExportMime='text/plain';
 status.textContent='正在打开保存位置…';nativeRoute('/__export_highlights__');return true;
}
$('export-notes').onclick=exportNotes;

// Native UI uses the existing main-frame route bridge, never a bridge in book frames.
const LOOKUP_STORE='shuheng.flow.lookup.sources.v1';
let lookupTimer=0,lookupCandidate='';window.portLookupSelection='';
function lookupTerm(text){const term=String(text||'').replace(/\u00ad/g,'').trim();return term.length<=500?term:'';}
function observeLookup(text){const term=lookupTerm(text);if(term===lookupCandidate)return;lookupCandidate=term;clearTimeout(lookupTimer);window.portLookupSelection='';if(term)lookupTimer=setTimeout(()=>{window.portLookupSelection=term;},450);}
function sourceUrl(template,term){try{if(typeof template!=='string'||template.length>4000||!template.includes('{word}'))return null;const authority=template.match(/^https?:\/\/([^/?#]+)/i)?.[1];if(!authority||authority.includes('{word}'))return null;const u=new URL(template.split('{word}').join(encodeURIComponent(term)));const host=u.hostname.toLowerCase().replace(/\.+$/,'');if(!['http:','https:'].includes(u.protocol)||!host||u.username||u.password||template.includes('\\')||host==='appassets.androidplatform.net'||host.endsWith('.appassets.androidplatform.net')||u.href.length>12000||u.host.includes('{'))return null;return u.href;}catch(_){return null;}}
function validSources(a){return Array.isArray(a)&&a.length<=30&&a.every(x=>x&&typeof x.title==='string'&&x.title.trim()&&x.title.length<=100&&sourceUrl(x.url,'test'))&&JSON.stringify(a).length<=48000;}
function readSources(){try{const raw=localStorage.getItem(LOOKUP_STORE);const a=raw===null?JSON.parse(localStorage.getItem('calibre-port-stage1.1-settings')||'{}').prefs?.word_actions||[]:JSON.parse(raw);return validSources(a)?a.map(x=>({title:x.title,url:x.url})):[];}catch(_){return [];}}
window.portGetCustomLookupSources=readSources;
window.portSetCustomLookupSources=a=>{if(!validSources(a))return false;try{localStorage.setItem(LOOKUP_STORE,JSON.stringify(a.map(x=>({title:x.title,url:x.url}))));return true;}catch(_){return false;}};
function nativeRoute(path){location.href=path;}
function currentQuote(){if(!selected)return '';const e=chapterEntry(selected.chapter),doc=e?.frame.contentDocument;if(!doc||doc.body.textContent.slice(selected.start,selected.end)!==selected.quote)return '';return selected.quote;}
// The raw UTF-16 anchor matches the exact rendered document text, not the search index.
function quoteContext(all,start,end){
 let a=Math.max(0,start-150),b=Math.min(all.length,end+150);
 // Do not cut a Unicode surrogate pair at the context boundaries.
 if(a>0&&all.charCodeAt(a)>=0xdc00&&all.charCodeAt(a)<=0xdfff)a++;
 if(b<all.length&&all.charCodeAt(b-1)>=0xd800&&all.charCodeAt(b-1)<=0xdbff)b--;
 return {before:all.slice(a,start),after:all.slice(end,b)};
}
// Expand within the mounted chapter only. All candidates are contiguous raw UTF-16 slices;
// never invent paragraph separators or use the normalized search-index offsets.
function quoteBlock(doc,node){
 const semantic='p,h1,h2,h3,h4,h5,h6,li,dt,dd,pre,caption,figcaption,td,th';
 const container='div,section,article,blockquote,aside,header,footer,main,figure,address';
 const el=node.nodeType===1?node:node.parentElement;
 const block=el?.closest(semantic)||el?.closest(container);
 if(!block||block===doc.body)return null;
 const a=offsetOf(doc,block,0),b=offsetOf(doc,block,block.childNodes.length);
 return a!==null&&b!==null&&b>a?[a,b]:null;
}
function quoteSentences(raw,base){
 if(raw.length>100000)return [];
 // Intl.Segmenter handles punctuation, abbreviations and Unicode for supported locales.
 try{if(typeof Intl.Segmenter==='function')return Array.from(new Intl.Segmenter(undefined,{granularity:'sentence'}).segment(raw),x=>[base+x.index,base+x.index+x.segment.length]);}catch(_){}
 // Conservative fallback for older WebViews: sentence-ending punctuation and newline.
 const out=[];let start=0;for(const m of raw.matchAll(/[。！？!?]+[”’»」』）)\]]*|\.(?=\s|$)[”’»」』）)\]]*|\r?\n+/gu)){const end=m.index+m[0].length;if(end>start)out.push([base+start,base+end]);start=end;}
 if(start<raw.length)out.push([base+start,base+raw.length]);return out;
}
function quoteRanges(doc,selection,all){
 const start=selection.start,end=selection.end,choices=[];
 function add(label,a,b,trim=false){
  if(!Number.isSafeInteger(a)||!Number.isSafeInteger(b)||a<0||b>all.length||a>start||b<end||b<=a)return;
  if(trim){while(a<start&&/\s/u.test(all[a]))a++;while(b>end&&/\s/u.test(all[b-1]))b--;}
  if(a>0&&all.charCodeAt(a)>=0xdc00&&all.charCodeAt(a)<=0xdfff)a--;
  if(b<all.length&&all.charCodeAt(b)>=0xdc00&&all.charCodeAt(b)<=0xdfff)b++;
  if(b-a>4000||!all.slice(a,b).trim())return;
  choices.push({label,start:a,text:all.slice(a,b),...quoteContext(all,a,b)});
 }
 const range=rangeAt(doc,start,end),first=range&&quoteBlock(doc,range.startContainer),last=range&&quoteBlock(doc,range.endContainer);
 if(first&&last&&first[0]<=start&&last[1]>=end){
  const same=first[0]===last[0]&&first[1]===last[1];
  const left=quoteSentences(all.slice(first[0],first[1]),first[0]);
  const right=same?left:quoteSentences(all.slice(last[0],last[1]),last[0]);
  const i=left.findIndex(x=>x[0]<=start&&start<x[1]),j=right.findIndex(x=>x[0]<end&&end<=x[1]);
  if(i>=0&&j>=0){
   add('完整句子',left[i][0],right[j][1],true);
   add('段内前后各一句',left[Math.max(0,i-1)][0],right[Math.min(right.length-1,j+1)][1],true);
   add('段内前后各三句',left[Math.max(0,i-3)][0],right[Math.min(right.length-1,j+3)][1],true);
  }
  add('完整段落',first[0],last[1],true);
 }
 for(const n of [50,150,300,500])add('前后各 '+n+' 字符',Math.max(0,start-n),Math.min(all.length,end+n));
 return choices;
}
window.portQuoteDraft=null;
$('collect-quote').onclick=()=>{
 const quote=currentQuote();if(!quote){recordStatus('请重新选择文字');return;}
 const e=chapterEntry(selected.chapter),doc=e.frame.contentDocument,all=doc.body.textContent;
 window.portQuoteDraft={chapter:selected.chapter,chapterTitle:groupForIndex[e.index]?.title||`第 ${e.index+1} 节`,start:selected.start,text:quote,...quoteContext(all,selected.start,selected.end),ranges:quoteRanges(doc,selected,all),palette:window.portReaderPalette||null};
 nativeRoute('/__collect_quote__');
};
$('copy-selection').onclick=()=>{const quote=currentQuote();if(!quote){recordStatus('请重新选择文字');return;}window.portClipboardText=quote;nativeRoute('/__copy_text__');};
window.portLookupSeed=()=>lookupTerm(currentQuote());
$('lookup-selection').onclick=()=>{const term=lookupTerm(currentQuote());if(!term){recordStatus('请选择不超过500字符的查询内容');return;}window.portLookupWord=term;window.portLookupTemplate='';window.portLookupSources=readSources().map(x=>({title:x.title,url:sourceUrl(x.url,term),template:x.url})).filter(x=>x.url);nativeRoute('/__local_lookup__');};

// Literal full-book search. Derive the exact same text stream as populate(),
// without mounting extra iframes or inserting search text into the book DOM.
function searchableText(tree){if(tree?.n!=='html')throw Error('章节结构不支持');const body=child(tree,'body');if(!body)throw Error('缺少正文');const pieces=[];let count=0;function walk(node,depth){if(++count>MAX_NODES||depth>100)throw Error('章节结构超过安全上限');if(!supportedNode(node))return;if(typeof node.x==='string')pieces.push(node.x);for(const c of node.c||[]){walk(c,depth+1);if(typeof c.l==='string')pieces.push(c.l);}}if(typeof body.x==='string')pieces.push(body.x);for(const c of body.c||[]){walk(c,0);if(typeof c.l==='string')pieces.push(c.l);}return pieces.join('');}
let searchGeneration=0,searching=false,searchAbort=null;
// One continuous virtual list; keep only visible rows and a small overscan in the DOM.
const SEARCH_ROW_PX=112,SEARCH_OVERSCAN=8,SEARCH_MAX_TRACK=8000000;
let searchMatches=[],searchScrollTop=0,searchRenderFrame=0,searchFirst=-1,searchLast=-1,searchRenderedTotal=-1,searchCurrentIndex=-1,searchRenderedCurrent=-2;
function cancelSearch(){++searchGeneration;searchAbort?.abort();searchAbort=null;searching=false;}
function closeSearch(){if(!$('search-panel').hidden)searchScrollTop=searchBody.scrollTop;cancelSearch();$('search-run').disabled=false;$('search-stop').disabled=true;$('search-panel').hidden=true;return true;}
window.portCloseSearch=()=>!$('search-panel').hidden&&closeSearch();
function updateSearchNavigation(){
 const count=searchMatches.length,current=searchCurrentIndex;$('search-current').textContent=!count?'尚无搜索结果':current>=0?`第 ${current+1} 条 / 共 ${count} 条`:`共 ${count} 条结果`;
 $('search-prev').disabled=$('search-next').disabled=count===0;
}
function jumpSearchResult(index){
 if(!Number.isInteger(index)||index<0||index>=searchMatches.length)return false;
 searchCurrentIndex=index;searchScrollTop=searchBody.scrollTop;updateSearchNavigation();renderSearchResults();const m=searchMatches[index];closeSearch();locate({chapter:spine[m.index],start:m.start,end:m.end,quote:m.quote,kind:'search'}).then(ok=>{if(!ok)recordStatus('搜索结果无法定位，请重试');});return true;
}
function openSearch(){
 if(!spine?.length||modalOpen())return;
 resetStatsAnchor();$('search-panel').hidden=false;updateSearchNavigation();if(searchMatches.length){searchBody.scrollTop=searchScrollTop;renderSearchResults();}else $('search-query').focus();
}
$('search-prev').onclick=()=>{if(searchMatches.length)jumpSearchResult(searchCurrentIndex<0?searchMatches.length-1:(searchCurrentIndex-1+searchMatches.length)%searchMatches.length);};
$('search-next').onclick=()=>{if(searchMatches.length)jumpSearchResult(searchCurrentIndex<0?0:(searchCurrentIndex+1)%searchMatches.length);};
const searchBody=mountSecondaryPanel('search-panel','本书搜索',closeSearch,null,'search-close');
searchBody.addEventListener('scroll',scheduleSearchRender,{passive:true});
window.addEventListener('resize',scheduleSearchRender);
$('search-scope').onclick=()=>{
 if(busy||restoring)return;
 const p=positionNow();if(!p){recordStatus('阅读位置尚未就绪，请重试');return;}
 savePosition();resetStatsAnchor();stopAuto();cancelSearch();$('search-run').disabled=false;$('search-stop').disabled=true;
 $('search-query').blur();
 const v=themeVars();window.portCrossRequest={term:$('search-query').value.trim(),caseSensitive:$('search-case').checked,flow:true,flowPosition:p,palette:{bg:v.paper,fg:v.ink,muted:v.muted,line:v.line,field:v.surface}};
 nativeRoute('/__cross_search__');
};
// The library index excludes ruby annotations and image/math text. Reconstruct its
// projection from the mounted DOM, mapping projected offsets back to DOM offsets.
function crossProjection(doc){let flat='',parts=[];for(const n of textNodes(doc)){if(n.n.parentElement?.closest('script,style,title,head,img,math,rt,rp,rtc'))continue;const start=flat.length;flat+=n.n.data;parts.push({start,end:flat.length,dom:n.start});}return {flat,parts};}
function crossOffset(doc,t){
 if(!t||typeof t.text!=='string'||!t.text||t.text.length>500||typeof t.before!=='string'||typeof t.after!=='string'||t.before.length>75||t.after.length>75||!Number.isSafeInteger(t.offset)||t.offset<0)return null;
 const {flat,parts}=crossProjection(doc),s=t.offset,e=s+t.text.length;
 if(flat.slice(s,e)!==t.text||flat.slice(Math.max(0,s-75),s)!==t.before||flat.slice(e,e+75)!==t.after)return null;
 const a=parts.find(x=>x.start<=s&&s<x.end),b=parts.find(x=>x.start<e&&e<=x.end);if(!a||!b)return null;
 return {start:a.dom+s-a.start,end:b.dom+e-b.start};
}
let crossReady=false,crossPending=null,crossSerial=0;
async function consumeCross(){
 if(!crossReady||!crossPending)return;
 const t=crossPending;crossPending=null;const serial=++crossSerial,i=spineIndex(t.path);
 if(i<0){recordStatus('跨书检索定位失败：章节不存在，请重建索引');return;}
 await go(i,'',true);if(serial!==crossSerial)return;
 const entry=chapterEntry(t.path),doc=entry?.frame.contentDocument,at=doc&&crossOffset(doc,t);
 if(!at){recordStatus('跨书检索定位失败：索引与正文不一致，请重建索引');return;}
 const quote=doc.body.textContent.slice(at.start,at.end);
 if(!await locate({chapter:t.path,start:at.start,end:at.end,quote,kind:'search'})){recordStatus('跨书检索定位失败，请重试');return;}
 // Transient highlight only; never create a permanent annotation or native selection.
 const active=chapterEntry(t.path),d=active?.frame.contentDocument,r=d&&rangeAt(d,at.start,at.end);
 if(r&&d.defaultView.CSS?.highlights&&d.defaultView.Highlight){const style=d.createElement('style');style.textContent='::highlight(shuheng-cross-hit){background:#e8b94e;color:#302c27}';d.head.append(style);d.defaultView.CSS.highlights.set('shuheng-cross-hit',new d.defaultView.Highlight(r));setTimeout(()=>{d.defaultView?.CSS?.highlights?.delete('shuheng-cross-hit');style.remove();},5000);}
}
window.portCrossJump=t=>{crossPending=t;consumeCross().catch(()=>recordStatus('跨书检索定位失败，请重试'));};
function flowReturn(){try{const raw=new URLSearchParams(location.search).get('flowReturn');if(!raw||raw.length>32000)return null;const p=JSON.parse(raw);
 if(p.kind==='quotation'){if(!spineContains(p.chapter)||!Number.isSafeInteger(p.offset)||p.offset<0||typeof p.quote!=='string'||!p.quote.trim()||p.quote.length>4000||typeof p.before!=='string'||p.before.length>150||typeof p.after!=='string'||p.after.length>150)return null;return {chapter:p.chapter,offset:p.offset,quote:p.quote,before:p.before,after:p.after,ratio:0,kind:'quotation'};}if(!spineContains(p.chapter)||!Number.isFinite(p.ratio)||p.ratio<0||p.ratio>1||typeof p.quote!=='string'||p.quote.length>40||!(p.offset===null||Number.isSafeInteger(p.offset)&&p.offset>=0))return null;return {chapter:p.chapter,offset:p.offset,quote:p.quote,ratio:p.ratio};}catch(_){return null;}}

$('search-stop').onclick=()=>{cancelSearch();$('search-run').disabled=false;$('search-stop').disabled=true;$('search-status').textContent=`${searchMatches.length} 条结果；已停止`;scheduleSearchRender();};
function matchPreview(i,text,start,end){return {index:i,start,end,quote:text.slice(start,end),before:(start>40?'…':'')+text.slice(Math.max(0,start-40),start),after:text.slice(end,end+55)+(end+55<text.length?'…':'')};}
function scheduleSearchRender(){
 if(searchRenderFrame||$('search-panel').hidden)return;
 searchRenderFrame=requestAnimationFrame(()=>{searchRenderFrame=0;renderSearchResults();});
}
function renderSearchResults(){
 if($('search-panel').hidden)return;
 const track=$('search-results'),count=searchMatches.length,logical=count*SEARCH_ROW_PX;
 const viewport=Math.max(1,searchBody.clientHeight),height=Math.min(logical,SEARCH_MAX_TRACK);
 track.style.height=height+'px';
 const rel=searchBody.getBoundingClientRect().top-track.getBoundingClientRect().top;
 const physical=Math.max(0,Math.min(Math.max(0,height-viewport),rel));
 const scale=height>viewport&&logical>height?(logical-viewport)/(height-viewport):1;
 const y=physical*scale;
 const first=Math.max(0,Math.floor(y/SEARCH_ROW_PX)-SEARCH_OVERSCAN);
 const last=Math.min(count,Math.ceil((y+viewport)/SEARCH_ROW_PX)+SEARCH_OVERSCAN);
 // A bounded scroll track avoids browser maximum element heights; all hits remain reachable.
 if(first===searchFirst&&last===searchLast&&count===searchRenderedTotal&&searchCurrentIndex===searchRenderedCurrent&&scale===1)return;
 searchFirst=first;searchLast=last;searchRenderedTotal=count;searchRenderedCurrent=searchCurrentIndex;
 const fragment=document.createDocumentFragment();
 for(let i=first;i<last;i++){
  const m=searchMatches[i],row=document.createElement('button');row.type='button';row.className='search-result';row.dataset.resultIndex=String(i);row.style.top=(i*SEARCH_ROW_PX-y+physical)+'px';row.setAttribute('aria-label',`第 ${i+1} 条：${groupForIndex[m.index]?.title||'第 '+(m.index+1)+' 节'}，${m.before}${m.quote}${m.after}`);
  const title=document.createElement('strong'),preview=document.createElement('div'),hit=document.createElement('mark');title.textContent=groupForIndex[m.index]?.title||`第 ${m.index+1} 节`;hit.textContent=m.quote;preview.append(document.createTextNode(m.before),hit,document.createTextNode(m.after));if(i===searchCurrentIndex)row.setAttribute('aria-current','true');row.append(title,preview);row.onclick=()=>jumpSearchResult(i);fragment.append(row);
 }
 track.replaceChildren(fragment);
}
function resetSearchResults(){
 if(searchRenderFrame)cancelAnimationFrame(searchRenderFrame);searchRenderFrame=0;
 searchMatches=[];searchFirst=-1;searchLast=-1;searchRenderedTotal=-1;searchCurrentIndex=-1;searchRenderedCurrent=-2;searchScrollTop=0;updateSearchNavigation();const track=$('search-results');track.replaceChildren();track.style.height='0px';searchBody.scrollTop=0;
}
async function runSearch(){
 if(!spine||searching)return;const query=$('search-query').value.trim();if(!query||query.length>500){$('search-status').textContent='请输入1–500字符';return;}
 const gen=++searchGeneration;searchAbort=new AbortController();const signal=searchAbort.signal;searching=true;resetSearchResults();$('search-status').textContent='正在搜索…';scheduleSearchRender();$('search-run').disabled=true;$('search-stop').disabled=false;
 const literal=query.replace(/[.*+?^${}()|[\]\\]/g,'\\$&'),re=new RegExp(literal,$('search-case').checked?'gu':'giu');let scanned=0,skipped=0;
 const report=()=>{if(gen!==searchGeneration)return;$('search-status').textContent=`${searchMatches.length} 条结果${skipped?`；${skipped} 节无法搜索`:''}`;updateSearchNavigation();scheduleSearchRender();};
 try{for(let i=0;i<spine.length;i++){if(gen!==searchGeneration)return;try{const {data}=await load(i,MAX_CHAPTER,signal);if(gen!==searchGeneration)return;const text=searchableText(data.tree);re.lastIndex=0;let match;
   while((match=re.exec(text))){searchMatches.push(matchPreview(i,text,match.index,match.index+match[0].length));if(searchMatches.length%512===0){report();await new Promise(r=>setTimeout(r,0));if(gen!==searchGeneration)return;}}
   scanned++;}catch(e){if(gen!==searchGeneration)return;skipped++;}report();await new Promise(r=>setTimeout(r,0));}
 }finally{if(gen===searchGeneration){report();searchAbort=null;searching=false;$('search-run').disabled=false;$('search-stop').disabled=true;}}
}
$('search-run').onclick=runSearch;$('search-query').addEventListener('keydown',e=>{if(e.key==='Enter'){e.preventDefault();runSearch();}});
document.addEventListener('visibilitychange',resetStatsAnchor);
window.addEventListener('pagehide',savePosition);window.addEventListener('pagehide',()=>{closeSearch();windowAbort?.abort();});document.addEventListener('visibilitychange',()=>{if(document.hidden)savePosition();});clearSelection();

function resource(name,value,kind){
 if(typeof value!=='string'||value.length>8192)return null;
 try{const u=new URL(value,location.origin+pathFor(name));if(u.origin!==location.origin||!u.pathname.startsWith('/book/')||u.search)return null;
 const p=decodeURIComponent(u.pathname.slice(6)), m=manifest.files[p]?.mimetype||'';
 if(kind==='css'?m!=='text/css':!/^image\/(jpeg|png|gif|webp|bmp|avif)$/.test(m))return null;
 return u.pathname+u.hash;}catch(_){return null;}
}
async function boundedJson(url,limit,signal){const r=await fetch(url,signal?{signal}:undefined);if(!r.ok)throw Error('资源读取失败');
 if(!r.body||!r.body.getReader)throw Error('当前 WebView 不支持受限读取');const reader=r.body.getReader(), decoder=new TextDecoder('utf-8',{fatal:true});let size=0,parts=[];
 let complete=false;try{for(;;){if(signal?.aborted)throw Error('章节读取已取消');const {done,value}=await reader.read();if(signal?.aborted)throw Error('章节读取已取消');if(done){complete=true;break;}size+=value.byteLength;if(size>limit)throw Error('章节资源超过安全上限');parts.push(decoder.decode(value,{stream:true}));}parts.push(decoder.decode());return {data:JSON.parse(parts.join('')),size};}finally{if(!complete){try{await reader.cancel();}catch(_){/* network already closed */}}reader.releaseLock();}}
function child(node,tag){return (node?.c||[]).find(n=>n.n===tag);}
function footnoteLinkNode(node,parentTag=''){
 const a=new Map((node?.a||[]).filter(x=>Array.isArray(x)&&typeof x[0]==='string').map(x=>[x[0],x[1]]));
 const roles=String(a.get('role')||'').toLowerCase().split(/\s+/),types=String(a.get('data-epub-type')||a.get('type')||'').toLowerCase().split(/\s+/),classes=String(a.get('class')||'').toLowerCase();
 const hasSup=items=>Array.isArray(items)&&items.some(c=>c?.n==='sup'||hasSup(c?.c));
 return roles.some(x=>['doc-noteref','doc-biblioref','doc-glossref'].includes(x))||types.includes('noteref')||/(^|[\s_-])(noteref|footnote-ref|footnote-link|endnote-ref)([\s_-]|$)/.test(classes)||parentTag==='sup'||hasSup(node?.c);
}
let footnotePanel=null,footnoteGeneration=0;
function closeFootnote(){if(!footnotePanel)return false;++footnoteGeneration;footnotePanel.remove();footnotePanel=null;return true;}
window.portFlowCloseFootnote=closeFootnote;
async function showFootnote(target,title='脚注'){
 if(!target||typeof target.name!=='string'||!manifest?.files?.[target.name]?.is_html){recordStatus('无法读取脚注目标');return false;}
 closeFootnote();stopAuto();const gen=++footnoteGeneration;
 const overlay=document.createElement('div');overlay.id='flow-footnote-overlay';overlay.setAttribute('role','dialog');overlay.setAttribute('aria-modal','true');overlay.setAttribute('aria-label','脚注');
 const card=document.createElement('section');card.id='flow-footnote-card';const head=document.createElement('div');head.id='flow-footnote-head';const heading=document.createElement('strong');heading.id='flow-footnote-title';heading.textContent=String(title||'脚注').slice(0,160);
 const jump=document.createElement('button');jump.type='button';jump.textContent='跳转原文';jump.disabled=!spineContains(target.name);jump.onclick=()=>{closeFootnote();if(spineContains(target.name))go(spineIndex(target.name),typeof target.frag==='string'?target.frag:'');};
 const close=document.createElement('button');close.type='button';close.textContent='关闭';close.onclick=closeFootnote;head.append(heading,jump,close);
 const frame=document.createElement('iframe');frame.id='flow-footnote-frame';frame.title='脚注内容';frame.setAttribute('sandbox','allow-same-origin');
 const statusLine=document.createElement('div');statusLine.id='flow-footnote-status';statusLine.textContent='正在加载脚注……';card.append(head,statusLine);overlay.append(card);overlay.addEventListener('click',ev=>{if(ev.target===overlay)closeFootnote();});document.body.append(overlay);footnotePanel=overlay;
 let loaded;try{loaded=await loadNamedResource(target.name);}catch(e){if(footnotePanel===overlay){statusLine.textContent='脚注加载失败：'+String(e.message||e);}return false;}
 if(gen!==footnoteGeneration||footnotePanel!==overlay)return false;
 frame.addEventListener('load',()=>{
  if(gen!==footnoteGeneration||footnotePanel!==overlay)return;
  try{
   const doc=frame.contentDocument;populate(doc,loaded.data.tree,target.name,true);
   const anchor=typeof target.frag==='string'&&target.frag?doc.getElementById(target.frag):null;
   if(target.frag&&!anchor){statusLine.textContent='未找到脚注锚点，显示该文件正文';}
   else if(anchor){let chosen=null,fallback=null;for(let el=anchor;el&&el!==doc.body;el=el.parentElement){const roles=String(el.getAttribute('role')||'').toLowerCase().split(/\s+/),types=String(el.getAttribute('data-epub-type')||el.getAttribute('type')||'').toLowerCase().split(/\s+/);if(roles.some(x=>['doc-note','doc-footnote','doc-endnote','doc-rearnote'].includes(x))||types.some(x=>['note','footnote','endnote','rearnote'].includes(x))){chosen=el;break;}if(!fallback&&['li','p','div','aside','section'].includes(el.localName))fallback=el;}chosen=chosen||fallback||anchor;doc.body.replaceChildren(chosen.cloneNode(true));statusLine.textContent='';}
   else statusLine.textContent='';
   const style=doc.createElement('style');style.textContent='html{height:auto!important;min-height:0!important;max-height:none!important;overflow:auto!important;overscroll-behavior:contain;writing-mode:horizontal-tb!important}body{display:flow-root!important;width:auto!important;max-width:none!important;height:auto!important;min-height:0!important;max-height:none!important;margin:0!important;padding:12px!important;overflow:visible!important;column-count:auto!important;column-width:auto!important;writing-mode:horizontal-tb!important;touch-action:pan-y!important;overflow-wrap:anywhere!important}body,body *{user-select:text!important;-webkit-user-select:text!important}body img,body svg{max-width:100%!important;height:auto!important}';doc.head.append(style);
   for(const a of doc.querySelectorAll('a')){a.removeAttribute('href');a.style.textDecoration='underline';}
  }catch(e){statusLine.textContent='脚注显示失败：'+String(e.message||e);}
 },{once:true});
 frame.srcdoc=frameShell;card.append(frame);return true;
}
function populate(doc,tree,name,note=false){
 if(tree?.n!=='html')throw Error('不支持的章节结构');const body=child(tree,'body'),head=child(tree,'head');if(!body)throw Error('缺少正文');let count=0;
 function setAttrs(el,node){for(const a of node.a||[]){if(!Array.isArray(a)||typeof a[1]!=='string')continue;const [k,v]=a;if(attrs.has(k)||el.namespaceURI===mathNS&&mathAttrs.has(k)){el.setAttribute(k,v);continue;}
 if(k==='src'||k==='href'){if(el.localName==='use'&&k==='href'&&/^#[^\s]+$/.test(v)){el.setAttribute('href',v);continue;}if(el.localName==='img'||el.localName==='image'){const src=resource(name,v,'img');if(src){el.setAttribute(el.localName==='img'?'src':'href',src);if(el.localName==='img'&&manifest.raster_cover_name&&src===pathFor(manifest.raster_cover_name))el.dataset.flowCover='';}}}}}
 function append(parent,node,depth=0,inSvg=false,parentTag=''){if(++count>MAX_NODES||depth>100)throw Error('章节结构超过安全上限');
 if(!supportedNode(node))return;const svg=(inSvg||node.n==='svg'||node.s===1)&&svgTags.has(node.n);const el=node.m===1?doc.createElementNS(mathNS,node.n):svg?doc.createElementNS(svgNS,node.n):doc.createElement(node.n);setAttrs(el,node);
 if(node.n==='a'){const a=(node.a||[]).find(a=>a[0]==='data-'+manifest.link_uid);if(a)try{const target=JSON.parse(a[1]);if(manifest.files?.[target.name]?.is_html){el.href='#';if(footnoteLinkNode(node,parentTag)){el.addEventListener('click',ev=>{ev.preventDefault();ev.stopPropagation();showFootnote(target,el.textContent.trim()||'脚注');});}else if(spineContains(target.name)){el.addEventListener('click',ev=>{ev.preventDefault();go(spineIndex(target.name),typeof target.frag==='string'?target.frag:'');});}}}catch(_){} }
 if(typeof node.x==='string')el.append(doc.createTextNode(node.x));for(const c of node.c||[]){append(el,c,depth+1,svg,node.n);if(typeof c.l==='string')el.append(doc.createTextNode(c.l));}parent.append(el);}
 setAttrs(doc.documentElement,tree);setAttrs(doc.body,body);
 for(const n of head?.c||[]){if(n.n==='style'&&typeof n.x==='string'){const style=doc.createElement('style');style.textContent=n.x;doc.head.append(style);}else if(n.n==='link'){const a=new Map((n.a||[]).map(x=>[x[0],x[1]]));const href=resource(name,a.get('href'),'css');if(href&&a.get('rel')==='stylesheet'){const link=doc.createElement('link');link.rel='stylesheet';link.href=href;doc.head.append(link);}}}
 if(typeof body.x==='string')doc.body.append(doc.createTextNode(body.x));for(const n of body.c||[]){append(doc.body,n);if(typeof n.l==='string')doc.body.append(doc.createTextNode(n.l));}
 chapterAppearance(doc,note);
 doc.addEventListener('click',ev=>{if(ev.target.closest?.('a'))ev.preventDefault();});
}
// Preserve the screen position of an existing chapter when inserting/removing
// a preceding chapter. Disable browser auto-anchoring to avoid double correction.
const header=()=>0; // menu is an overlay, never part of the reading geometry
function visible(e){const r=e.frame.getBoundingClientRect();return r.bottom>header()&&r.top<innerHeight;}
function anchor(){const e=frames.find(e=>e.ready&&visible(e));return e?{e,y:e.frame.getBoundingClientRect().top}:null;}
function compensate(a){if(a?.e.frame.isConnected){const d=a.e.frame.getBoundingClientRect().top-a.y;if(Math.abs(d)>.5)window.scrollBy(0,d);lastY=scrollY;}}
function measure(entry){if(entry.gen!==epoch||!entry.frame.isConnected)return;const doc=entry.frame.contentDocument;if(!doc?.body)return;
 if(paged()){const h=innerHeight;if(Math.abs(entry.frame.clientHeight-h)>0){const a=busy?null:anchor();entry.frame.style.height=h+"px";applyPageLayout(doc);compensate(a);}renderInk(entry);return;}
 const h=Math.ceil(Math.max(doc.body.getBoundingClientRect().height,doc.body.scrollHeight));if(!Number.isFinite(h)||h>MAX_HEIGHT){status('章节高度超过安全限制');if(!entry.ready)throw Error('章节高度超过安全限制');blocked.set(entry.index,'章节高度超过安全限制');return;}
 const old=entry.frame.getBoundingClientRect(),next=Math.max(1,h,mode==='confirm'&&logicalGroup(entry.index).end===entry.index?Math.max(0,Math.ceil(innerHeight-header())-frames.filter(f=>f.index>=logicalGroup(entry.index).start&&f.index<entry.index&&f.ready).reduce((n,f)=>n+f.frame.getBoundingClientRect().height,0)):0);if(Math.abs(next-old.height)<1){renderInk(entry);return;}if(entry.ready&&visible(entry))resetStatsAnchor();const a=busy?null:anchor();entry.frame.style.height=next+'px';compensate(a);renderInk(entry);if(!busy)schedule();}
function dispose(e){e.observer?.disconnect();e.cancel?.();e.frame.remove();}
function remove(e){const a=busy?null:anchor();dispose(e);frames=frames.filter(x=>x!==e);total-=e.size;totalNodes-=e.nodes;compensate(a);}
function clear(){if(selected)dismissSelection();for(const f of frames)dispose(f);frames=[];strip.replaceChildren();total=0;totalNodes=0;}
function frameFor(index,data,size,nodes,gen){return new Promise((resolve,reject)=>{const f=document.createElement('iframe');f.title='章节 '+(index+1);f.dataset.index=String(index);f.dataset.resourceBytes=String(size);f.dataset.treeNodes=String(nodes);f.setAttribute('sandbox','allow-same-origin');f.setAttribute('scrolling','no');const entry={frame:f,index,gen,size,nodes,ready:false};const a=busy?null:anchor();const next=frames.find(e=>e.index>index);frames.push(entry);frames.sort((a,b)=>a.index-b.index);total+=size;totalNodes+=nodes;
 let timer;const finish=(error)=>{clearTimeout(timer);f.removeEventListener('load',onload);entry.cancel=null;data=null;error?reject(error):resolve();};entry.cancel=()=>finish();timer=setTimeout(()=>finish(Error('章节初始化超时')),8000);
 function onload(){if(gen!==epoch||!f.isConnected){finish();return;}try{const doc=f.contentDocument;populate(doc,data.tree,spine[index]);applyReferenceMode(entry);installReviewEntry(entry);bindInput(doc);bindPageInput(doc);bindMenuTap(doc,entry);bindImageInput(doc);bindAutoInput(doc);bindCustomSelection(entry);measure(entry);entry.ready=true;applyMarks(entry);renderInk(entry);doc.addEventListener('selectionchange',()=>{if(f.isConnected&&gen===epoch)captureSelection(entry);});entry.observer=new ResizeObserver(()=>{try{measure(entry);scheduleSelectionTools();}catch(e){status(e.message+'');}});entry.observer.observe(doc.body);doc.addEventListener('load',ev=>{if(gen!==epoch||!f.isConnected)return;if(ev.target?.localName==='link'&&ev.target.rel==='stylesheet'&&entry.ready){chapterAppearance(doc);applyMarks(entry);}measure(entry);},true);doc.fonts?.ready.then(()=>measure(entry));doc.fonts?.addEventListener('loadingdone',()=>{if(statsAnchor?.entry===entry)resetStatsAnchor();});finish();}catch(e){finish(e);}}
 f.addEventListener('load',onload,{once:true});f.srcdoc=frameShell;strip.insertBefore(f,next?.frame||null);compensate(a);});}
function update(){if(!frames.length)return;refreshRunning();first=frames[0].index;last=frames[frames.length-1].index+1;status(`第 ${first+1}–${last} 节 / 共 ${spine.length} 节`+(blocked.size?'（部分章节预加载失败，可手动跳转）':''));}
function scrollToIndex(index,frag){const e=frames.find(x=>x.index===index&&x.ready);if(!e)return;const target=frag?e.frame.contentDocument.getElementById(frag):null;
 if(paged()){if(target)pageAtRect(e,target.getBoundingClientRect());else{setPage(e,0);clampTo(scrollY+e.frame.getBoundingClientRect().top);}refreshRunning();return;}
 const offset=target?.getBoundingClientRect().top||0;let y=window.scrollY+e.frame.getBoundingClientRect().top+offset-header();if(mode==='confirm'){const b=bounds(index);if(b)y=Math.min(b.hi,Math.max(b.lo,y));}window.scrollTo(0,y);lastY=scrollY;}
// JSON size and tree count are bounded proxies, not measured WebView heap usage.
function treeCost(tree){const stack=[[tree,0]];let count=0;while(stack.length){const [n,depth]=stack.pop();if(++count>MAX_NODES||depth>102)throw Error('章节结构超过安全上限');if(Array.isArray(n?.c))for(const c of n.c){if(count+stack.length>=MAX_NODES)throw Error('章节结构超过安全上限');stack.push([c,depth+1]);}}return count;}
async function load(index,limit,signal){const info=manifest.files[spine[index]];if(!info?.is_html||info.is_virtualized||Number(info.size)>MAX_CHAPTER)throw Error('章节超过连续阅读支持范围');const {data,size}=await boundedJson(pathFor(spine[index]),Math.min(MAX_CHAPTER,limit),signal);if(data.version!==1||data.tag_map||!data.tree)throw Error('不支持的章节数据');return {data,size,nodes:treeCost(data.tree)};}
async function loadNamedResource(name){const info=manifest.files?.[name];if(!info?.is_html||info.is_virtualized)throw Error('脚注资源不可用');const {data,size}=await boundedJson(pathFor(name),MAX_CHAPTER);if(data.version!==1||data.tag_map||!data.tree)throw Error('脚注结构不受支持');return {data,size,nodes:treeCost(data.tree)};}
function fits(n,bytes,nodes,limit=WINDOW){return n<=limit&&bytes<=MAX_BATCH&&nodes<=MAX_WINDOW_NODES;}
function deferCapacity(index,cost){capacity.set(index,{size:cost.size,nodes:cost.nodes});blocked.set(index,'窗口容量不足');}
async function go(index,frag='',fromLocate=false){
 if(!Number.isInteger(index)||index<0||index>=spine.length)return;const previous=fromLocate?null:positionNow();cancelViewportResize();++navigationSerial;if(!fromLocate)restoring=false;setMenu(false);stopAuto();dismissSelection();resetGate(index);
 if(!busy&&frames.some(e=>e.index===index&&e.ready)){scrollToIndex(index,frag);schedule();savePosition();recordNavigation(previous);return;}
 windowAbort?.abort();windowAbort=new AbortController();const signal=windowAbort.signal;
 const gen=++epoch;busy=true;pending=false;blocked.clear();capacity.clear();clear();const lo=Math.max(0,Math.min(index-2,spine.length-INITIAL_WINDOW)),hi=Math.min(spine.length,lo+INITIAL_WINDOW);status('正在读取章节……');
 try{const target=await load(index,MAX_CHAPTER,signal);if(gen!==epoch)return;await frameFor(index,target.data,target.size,target.nodes,gen);if(gen!==epoch)return;target.data=null;
 let left=index-1,right=index+1;
 while(left>=lo||right<hi){const i=right<hi&&(left<lo||right-index<=index-left)?right++:left--;const dir=i<index?-1:1;
  try{const cost=await load(i,MAX_CHAPTER,signal);if(gen!==epoch)return;if(!fits(frames.length+1,total+cost.size,totalNodes+cost.nodes)){deferCapacity(i,cost);if(dir>0)right=hi;else left=lo;continue;}await frameFor(i,cost.data,cost.size,cost.nodes,gen);if(gen!==epoch)return;}
  catch(e){if(gen!==epoch)return;const failed=frames.find(x=>x.index===i);if(failed)remove(failed);blocked.set(i,e.message);if(dir>0)right=hi;else left=lo;}}
 busy=false;update();scrollToIndex(index,frag);schedule();savePosition();recordNavigation(previous);
 }catch(e){if(gen!==epoch)return;clear();busy=false;status('无法加载阅读窗口：'+e.message+'。原书及阅读记录已保留。');}}
// Plan every eviction before mutating the strip. Keep visible or selected text.
function canEvict(e,dir,margin=innerHeight){if(!e.ready||selected?.chapter===spine[e.index])return false;const r=e.frame.getBoundingClientRect();return dir>0?r.bottom<header()-margin:r.top>innerHeight+margin;}
function evictionPlan(dir,cost){const n=frames.length,bytes=total+cost.size,nodes=totalNodes+cost.nodes;if(fits(n+1,bytes,nodes))return [];
 const ordered=dir>0?frames:[...frames].reverse();const span=frames[n-1].frame.getBoundingClientRect().bottom-frames[0].frame.getBoundingClientRect().top;
 const compact=bytes<=2*1024*1024&&nodes<=20000&&(span/n<innerHeight*1.5/WINDOW||n>WINDOW);
 if(compact&&span<innerHeight*1.5&&fits(n+1,bytes,nodes,COMPACT_WINDOW))return [];
 // First try the normal window. A compact strip that is already larger than
 // eight frames must not be forced below eight while many tiny frames are visible.
 for(const limit of compact?[WINDOW,COMPACT_WINDOW]:[WINDOW]){if(fits(n+1,bytes,nodes,limit))return [];
 for(const margin of [innerHeight,24]){let b=bytes,k=nodes;const drop=[];for(const e of ordered){if(n-drop.length<=1||!canEvict(e,dir,margin))break;drop.push(e);b-=e.size;k-=e.nodes;if(fits(n-drop.length+1,b,k,limit))return drop;}}}

 return null;}
async function extend(dir){if(busy||pending||!frames.length)return;const index=dir>0?last:first-1;if(index<0||index>=spine.length||blocked.has(index))return;
 const gen=epoch;pending=true;let added=false;
 try{const cost=await load(index,MAX_CHAPTER,windowAbort?.signal);if(gen!==epoch)return;
 if(viewportChanging())return;
 const plan=evictionPlan(dir,cost);if(!plan){deferCapacity(index,cost);return;}for(const e of plan)remove(e);
 added=true;await frameFor(index,cost.data,cost.size,cost.nodes,gen);if(gen!==epoch)return;
 }catch(e){if(gen!==epoch)return;if(added){const entry=frames.find(x=>x.index===index);if(entry)remove(entry);}blocked.set(index,e.message);}
 finally{if(gen===epoch){pending=false;update();schedule();}}}
function tick(){raf=0;if(busy||pending||inkSession||viewportChanging()||!frames.length)return;update();
 const start=frames[0].frame.getBoundingClientRect().top,end=frames[frames.length-1].frame.getBoundingClientRect().bottom;
 for(const [i,cost] of capacity){if(i!==first-1&&i!==last){capacity.delete(i);blocked.delete(i);continue;}if(evictionPlan(i===last?1:-1,cost)){capacity.delete(i);blocked.delete(i);}}
 const before=first>0&&start>header()-innerHeight*(direction<0?1.8:1.5)&&!blocked.has(first-1),after=last<spine.length&&end<innerHeight*(direction>0?2.8:2.5)&&!blocked.has(last);
 if(before&&after)extend(direction);else if(after)extend(1);else if(before)extend(-1);}
function schedule(){if(!raf)raf=requestAnimationFrame(tick);}

window.addEventListener('scroll',()=>{
 const y=scrollY,old=lastY,d=y-old;
 if(viewportChanging()){lastY=y;scheduleSelectionTools();return;}
 if(Math.abs(d)>2){direction=d>0?1:-1;guardScroll(y,old);}refreshRunning();
 lastY=scrollY;
 if(Math.abs(scrollY-viewportAnchorY)>2)viewportPinned=false;
 scheduleSelectionTools();schedule();queuePosition();
},{passive:true});
let colorResizeTimer=0;
function restoreViewportAnchor(position){
 if(mode==='confirm'&&gate){const b=bounds();if(b)clampTo(gate.dir>0?b.hi:b.lo);return true;}
 const entry=position&&chapterEntry(position.chapter);if(!entry)return false;
 if(!restoreAppearanceAnchor(entry,position))scrollToTextTop(entry,position.ratio*entry.frame.getBoundingClientRect().height);
 return true;
}
function finishViewportResize(serial,nav,position){
 resetStatsAnchor();
 if(serial!==viewportResizeSerial||nav!==navigationSerial||!viewportResizeActive)return;
 if(viewportWidth!==innerWidth||viewportHeight!==innerHeight)return; // next resize event owns the transaction
 if(busy||restoring){viewportResizeTimer=setTimeout(()=>finishViewportResize(serial,nav,position),120);return;}
 for(const e of frames){try{measure(e);}catch(error){status(error.message+'');}}
 const restored=restoreViewportAnchor(position);
 // Keep the transaction locked until programmatic scroll events have drained.
 requestAnimationFrame(()=>requestAnimationFrame(()=>{
  if(serial!==viewportResizeSerial||nav!==navigationSerial||!viewportResizeActive||viewportWidth!==innerWidth||viewportHeight!==innerHeight)return;
  viewportResizeActive=false;lastY=scrollY;
  viewportAnchor=restored&&!(mode==='confirm'&&gate)?position:positionNow();
  viewportAnchorY=scrollY;viewportPinned=!!viewportAnchor;
  resetStatsAnchor();scheduleSelectionTools();savePosition();schedule();
  const entry=viewportAnchor&&chapterEntry(viewportAnchor.chapter),p=viewportAnchor;
  if(entry)reanchorAfterFontLoad(entry,()=>{
   if(serial!==viewportResizeSerial||!viewportPinned||Math.abs(scrollY-viewportAnchorY)>2)return false;
   const ok=restoreViewportAnchor(p);viewportAnchorY=scrollY;return ok;
  });
 }));
}
window.addEventListener('resize',()=>{
 if(viewportWidth===innerWidth&&viewportHeight===innerHeight)return;
 // The old geometry may already be gone when resize is delivered. Use the
 // pre-resize snapshot, never sample a caret from a half-reflowed viewport.
 const position=!busy&&!restoring&&!inkSession?viewportAnchor:null;
 viewportWidth=innerWidth;viewportHeight=innerHeight;
 viewportResizeActive=true;const serial=++viewportResizeSerial,nav=navigationSerial;
 ++appearanceRevision;clearTimeout(timer);clearTimeout(viewportResizeTimer);clearTimeout(colorResizeTimer);
 resetStatsAnchor();scheduleSelectionTools();
 for(const e of frames){try{if(e.ready)applyPageLayout(e.frame.contentDocument);measure(e);}catch(error){status(error.message+'');}}
 if(position)restoreViewportAnchor(position);
 colorResizeTimer=setTimeout(()=>{
  if(serial!==viewportResizeSerial||nav!==navigationSerial)return;
  if(appearance.override==='smart'||forceThemeColors())for(const e of frames){
   if(e.ready){chapterAppearance(e.frame.contentDocument);applyMarks(e);measure(e);}
  }
 },180);
 viewportResizeTimer=setTimeout(()=>finishViewportResize(serial,nav,position),280);
});
// Preview adaptation of tools/image_viewer.js: preserve the original image resource,
// icon toolbar, zoom and pan; route only manifest-approved local raster images.
const base=location.origin;
function path(raw){
 if(typeof raw!=='string'||!raw||raw.length>8192)return null;
 try{const u=new URL(raw,base+'/');if(u.origin!==base||u.username||u.password||!u.pathname.startsWith('/book/')||u.search)return null;const name=decodeURIComponent(u.pathname.slice(6));if(!/^image\/(jpeg|png|gif|webp|bmp|avif)$/.test(manifest?.files?.[name]?.mimetype||''))return null;return u.pathname;}catch(_){return null;}
}
function source(el){if(!el)return null;const tag=(el.localName||'').toLowerCase();if(tag!=='img'&&tag!=='image')return null;
 const raw=el.currentSrc||el.getAttribute('src')||el.getAttribute('href')||el.getAttributeNS('http://www.w3.org/1999/xlink','href');
 if(raw){const p=path(raw);if(p)return p;}
 const name=el.getAttribute('data-calibre-src');if(!name)return null;if(name.startsWith('/book/'))return path(name);
 if(/^[a-z][a-z0-9+.-]*:|^\/|\\/i.test(name)||name.split('/').some(x=>x==='..'||x==='.'))return null;
 return path('/book/'+name.split('/').map(encodeURIComponent).join('/'));
}
const imageClamp=(v,a,b)=>Math.max(a,Math.min(b,v));
let overlay=null, cleanup=null;
function closeImage(){if(!overlay)return false;if(cleanup)cleanup();overlay.remove();overlay=null;cleanup=null;return true;}
function showImage(raw){const src=path(raw);if(!src||window!==window.top||modalOpen())return false;dismissSelection();resetStatsAnchor();stopAuto();closeImage();
 const d=document, make=(tag,css)=>{const e=d.createElement(tag);e.style.cssText=css||'';return e;};
 const bg='var(--paper,#f5f0e6)',fg='var(--ink,#302c27)',line='var(--line,#a39b8e)';
 const panel=make('div',`position:fixed;inset:0;z-index:2147483647;display:flex;flex-direction:column;background:${bg};color:${fg};font:14px system-ui;`);overlay=panel;panel.setAttribute('role','dialog');panel.setAttribute('aria-label','图片查看器');panel.setAttribute('aria-modal','true');panel.id='flow-image-viewer';panel.tabIndex=-1;panel.style.touchAction='none';
 const header=make('div',`display:flex;align-items:center;min-height:44px;gap:4px;padding:0 8px;border-bottom:1px solid ${line};`);panel.append(header);
 const title=make('span','flex:1;min-width:0;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;');title.textContent='图片';header.append(title);
 const toolbar=make('div',`display:flex;align-items:center;justify-content:space-around;min-height:44px;border-bottom:1px solid ${line};`);panel.append(toolbar);
 const tip=make('div',`position:absolute;top:96px;left:50%;transform:translateX(-50%);z-index:2;max-width:90%;padding:7px 12px;border:1px solid ${line};border-radius:8px;background:${bg};color:${fg};box-shadow:0 2px 8px #0003;pointer-events:none;white-space:nowrap;`);tip.hidden=true;tip.setAttribute('role','status');panel.append(tip);
 const icons={fit:'<path d="M8 3H3v5m13-5h5v5M3 16v5h5m13-5v5h-5"/><rect x="7" y="7" width="10" height="10" rx="1"/>',original:'<rect x="3" y="3" width="18" height="18" rx="2"/><path d="M6.5 10l2-2v8m-2 0h4m3-5h.1m-.1 3h.1m2.9-4 2-2v8m-2 0h4"/>',copy:'<rect x="8" y="8" width="12" height="12" rx="2"/><path d="M16 8V6a2 2 0 0 0-2-2H6a2 2 0 0 0-2 2v8a2 2 0 0 0 2 2h2"/>',save:'<path d="M12 3v12m-5-5 5 5 5-5M4 16v4h16v-4"/>',share:'<circle cx="18" cy="5" r="3"/><circle cx="6" cy="12" r="3"/><circle cx="18" cy="19" r="3"/><path d="m8.6 10.5 6.8-4m-6.8 7 6.8 4"/>',close:'<path d="m6 6 12 12M18 6 6 18"/>'};
 let tipTimer=0;const clearPress=[];
 function hideTip(){clearTimeout(tipTimer);tip.hidden=true;}
 function showTip(label){hideTip();tip.textContent=label;tip.hidden=false;tipTimer=setTimeout(hideTip,1800);}
 function button(label,icon,fn,parent=toolbar){
  const b=make('button','display:flex;align-items:center;justify-content:center;height:44px;min-width:44px;flex:1;max-width:72px;padding:0;border:0;background:transparent;color:inherit;touch-action:manipulation;user-select:none;-webkit-touch-callout:none;');
  b.type='button';b.setAttribute('aria-label',label);b.innerHTML=`<svg aria-hidden="true" focusable="false" width="23" height="23" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round">${icons[icon]}</svg>`;
  let timer=0,held=false,start=null;
  function stop(){clearTimeout(timer);timer=0;start=null;}
  clearPress.push(stop);
  b.onpointerdown=e=>{if(e.button!==0)return;stop();hideTip();held=false;start={x:e.clientX,y:e.clientY};timer=setTimeout(()=>{held=true;showTip(label);},500);};
  b.onpointermove=e=>{if(start&&Math.hypot(e.clientX-start.x,e.clientY-start.y)>10)stop();};
  b.onpointerup=stop;b.onpointercancel=stop;b.onpointerleave=stop;
  b.oncontextmenu=e=>{e.preventDefault();};
  b.onkeydown=()=>{held=false;};
  b.onclick=e=>{if(held){held=false;e.preventDefault();e.stopPropagation();return;}held=false;hideTip();fn();};
  parent.append(b);return b;
 }
 button('关闭','close',closeImage,header).style.flex='0 0 44px';
 const stage=make('div','flex:1;min-height:0;position:relative;overflow:hidden;touch-action:none;user-select:none;');const img=make('img','position:absolute;max-width:none!important;max-height:none!important;transform-origin:center;pointer-events:none;user-select:none;');img.draggable=false;img.alt='';stage.append(img);panel.append(stage);
 let fit=1,z=1,x=0,y=0,ready=false;const points=new Map();let last=null;
 function bounds(){const w=stage.clientWidth,h=stage.clientHeight;return {w,h,mx:Math.max(0,(img.naturalWidth*fit*z-w)/2),my:Math.max(0,(img.naturalHeight*fit*z-h)/2)};}
 function draw(){if(!ready)return;const b=bounds();x=imageClamp(x,-b.mx,b.mx);y=imageClamp(y,-b.my,b.my);img.style.width=img.naturalWidth*fit+'px';img.style.height=img.naturalHeight*fit+'px';img.style.left='50%';img.style.top='50%';img.style.transform=`translate(-50%,-50%) translate(${x}px,${y}px) scale(${z})`;title.textContent=`${img.naturalWidth} × ${img.naturalHeight} (${Math.round(fit*z*100)}%)`;}
 function resize(){if(!ready)return;fit=Math.min(1,stage.clientWidth/img.naturalWidth,stage.clientHeight/img.naturalHeight);if(fit>0)draw();}
 function zoom(n,cx,cy){if(!ready)return;const r=stage.getBoundingClientRect(),a=cx-r.left-r.width/2,b=cy-r.top-r.height/2;const next=imageClamp(n,1,Math.max(8,1/fit));const ratio=next/z;x=a-(a-x)*ratio;y=b-(b-y)*ratio;z=next;draw();}
 function centerZoom(n){const r=stage.getBoundingClientRect();zoom(n,r.left+r.width/2,r.top+r.height/2);}
 const reset=button('适屏','fit',()=>{z=1;x=y=0;draw();});const original=button('原始大小','original',()=>{centerZoom(Math.max(1,1/fit));});
 function native(action){if(!ready)return;nativeRoute('/__image_action__?action='+action+'&path='+encodeURIComponent(src));}
 const actions=[button('复制图片','copy',()=>native('copy')),button('保存图片','save',()=>native('save')),button('分享图片','share',()=>native('share'))];
 for(const b of [reset,original,...actions])b.disabled=true;
 function snapshot(){const a=[...points.values()];if(a.length===1)return {x:a[0].x,y:a[0].y,d:0};if(a.length===2)return {x:(a[0].x+a[1].x)/2,y:(a[0].y+a[1].y)/2,d:Math.hypot(a[0].x-a[1].x,a[0].y-a[1].y)};return null;}
 stage.onpointerdown=e=>{if(points.size>=2)return;stage.setPointerCapture(e.pointerId);points.set(e.pointerId,{x:e.clientX,y:e.clientY});last=snapshot();};
 stage.onpointermove=e=>{if(!points.has(e.pointerId))return;points.set(e.pointerId,{x:e.clientX,y:e.clientY});const n=snapshot();if(n&&last){if(n.d&&last.d){zoom(z*n.d/last.d,last.x,last.y);x+=n.x-last.x;y+=n.y-last.y;}else if(!n.d&&!last.d){x+=n.x-last.x;y+=n.y-last.y;}draw();}last=n;};
 function end(e){points.delete(e.pointerId);last=snapshot();}stage.onpointerup=end;stage.onpointercancel=end;stage.onlostpointercapture=end;
 stage.ondblclick=e=>zoom(z>1?1:Math.min(3,Math.max(2,1/fit)),e.clientX,e.clientY);stage.onwheel=e=>{e.preventDefault();zoom(z*Math.exp(-e.deltaY*.002),e.clientX,e.clientY);};
 const key=e=>{if(e.key==='Escape'){e.preventDefault();e.stopPropagation();closeImage();}};d.addEventListener('keydown',key,true);
 const background=[chrome,selectionTools,strip];const focus=document.activeElement;for(const el of background)el.inert=true;const scrollStyle=document.documentElement.style.overflow;document.documentElement.style.overflow='hidden';const observer=new ResizeObserver(resize);observer.observe(stage);cleanup=()=>{document.documentElement.style.overflow=scrollStyle;for(const el of background)el.inert=false;if(focus?.isConnected)focus.focus({preventScroll:true});hideTip();clearPress.forEach(fn=>fn());observer.disconnect();d.removeEventListener('keydown',key,true);};
 img.onload=()=>{if(overlay!==panel)return;ready=img.naturalWidth>0&&img.naturalHeight>0;for(const b of [reset,original,...actions])b.disabled=!ready;resize();};img.onerror=()=>{title.textContent='无法加载图片';};
 d.body.append(panel);panel.focus({preventScroll:true});img.src=base+src;return true;
}

window.portFlowCloseImage=closeImage;
function bindImageInput(doc){let press=null,timer=0,held=null;
 const stop=()=>{clearTimeout(timer);press=null;};
 doc.addEventListener('pointerdown',ev=>{if(press){stop();return;}held=null;if(!ev.isPrimary||ev.button!==0)return;const el=ev.target.closest?.('img,image');const src=source(el);if(!src)return;press={id:ev.pointerId,x:ev.clientX,y:ev.clientY,el,src};timer=setTimeout(()=>{const a=press;stop();if(a&&a.el.isConnected&&doc.defaultView?.frameElement?.isConnected&&showImage(a.src))held=a.el;},550);},{passive:true});
 doc.addEventListener('pointermove',ev=>{if(press&&(ev.pointerId!==press.id||Math.hypot(ev.clientX-press.x,ev.clientY-press.y)>12))stop();},{passive:true});
 for(const type of ['pointerup','pointercancel','touchcancel','dragstart'])doc.addEventListener(type,stop,{passive:true});
 doc.addEventListener('contextmenu',ev=>{if(source(ev.target.closest?.('img,image')))ev.preventDefault();});
 doc.addEventListener('click',ev=>{if(held&&held===ev.target.closest?.('img,image')){ev.preventDefault();ev.stopImmediatePropagation();held=null;}},true);
 doc.addEventListener('dblclick',ev=>{const src=source(ev.target.closest?.('img,image'));if(src&&showImage(src)){ev.preventDefault();ev.stopImmediatePropagation();}},true);
}
// Auto scroll uses real elapsed time with fractional carry. No synthetic gestures.
const AUTO_KEY='shuheng.flow.autoscroll.v1';let autoPrefs={speed:30,pause:2,stopAtChapterEnd:false};
try{const a=JSON.parse(localStorage.getItem(AUTO_KEY)||'null');if(a&&Number.isFinite(a.speed)&&a.speed>=10&&a.speed<=120&&Number.isFinite(a.pause)&&a.pause>=0&&a.pause<=10)autoPrefs={speed:a.speed,pause:a.pause,stopAtChapterEnd:a.stopAtChapterEnd===true};}catch(_){}
function saveAutoPrefs(next){try{localStorage.setItem(AUTO_KEY,JSON.stringify(next));autoPrefs=next;return true;}catch(_){return false;}}
function setAutoSpeed(speed){if(!Number.isFinite(speed))return false;const next={...autoPrefs,speed:Math.max(10,Math.min(120,Math.round(speed)))};if(!saveAutoPrefs(next)){toastChrome('自动滚动速度保存失败');return false;}return true;}
let auto=null,autoRaf=0;
function modalOpen(){return ['records-panel','format-panel','search-panel','auto-panel','flow-footnote-overlay'].some(id=>{const e=$(id);return !!e&&!e.hidden;})||!!footnotePanel;}
// Use the leading visible line as the reading anchor. Work is bounded even
// when the viewport jumps over an unusually large chapter or a missing frame.
const STATS_LIMIT=4096;
const STATS_BLOCK='p,div,li,h1,h2,h3,h4,h5,h6,td,th,tr,section,article,blockquote,pre,dt,dd,figure,figcaption';
const STATS_EXCLUDE='rt,rp,rtc,svg,style,[hidden],[data-flow-review]';
let statsAnchor=null,statsScrollY=NaN,statsGeneration=-1,statsNavigation=-1,statsBeforeMenu=null;
function resetStatsAnchor(){statsAnchor=null;statsScrollY=NaN;}
function visibleStatsCaret(entry){
 const frame=entry.frame.getBoundingClientRect(),doc=entry.frame.contentDocument;
 const padding=parseFloat(doc.defaultView.getComputedStyle(doc.body).paddingLeft)||0;
 const top=Math.max(1,8-frame.top,paged()?parseFloat(doc.defaultView.getComputedStyle(doc.body).paddingTop)||0:0),bottom=Math.min(frame.height,innerHeight-frame.top,paged()?top+128:128-frame.top);
 const xs=[padding+1,padding+24,frame.width*.25,frame.width*.5].map(x=>Math.min(frame.width-1,Math.max(1,x)));
 for(let y=top;y<bottom;y+=6)for(const x of xs){
  const caret=doc.caretRangeFromPoint(x,y);
  const node=caret?.startContainer;
  if(node?.nodeType!==Node.TEXT_NODE||!doc.body.contains(node)||node.parentElement.closest(STATS_EXCLUDE)||doc.defaultView.getComputedStyle(node.parentElement).visibility!=='visible')continue;
  const rect=caret.getBoundingClientRect();
  if(!rect.height||rect.top>y+5||rect.bottom<y-5||paged()&&Math.abs(rect.left-x)>18)continue;
  let offset=caret.startOffset;
  const unit=node.data.charCodeAt(offset);
  if(unit>=0xdc00&&unit<=0xdfff&&offset>0)offset--;
  return {entry,node,offset};
 }
 return null;
}
function statsWalker(doc){
 return doc.createTreeWalker(doc.body,NodeFilter.SHOW_TEXT|NodeFilter.SHOW_ELEMENT,{acceptNode(node){
  if(node.nodeType===Node.TEXT_NODE)return doc.defaultView.getComputedStyle(node.parentElement).visibility==='visible'
   ?NodeFilter.FILTER_ACCEPT:NodeFilter.FILTER_SKIP;
  if(node.matches(STATS_EXCLUDE)||doc.defaultView.getComputedStyle(node).display==='none')return NodeFilter.FILTER_REJECT;
  return node.matches('br,hr')?NodeFilter.FILTER_ACCEPT:NodeFilter.FILTER_SKIP;
 }});
}
function statsBlock(node){return node.parentElement.closest(STATS_BLOCK);}
function statsPreceding(walker,start){
 // Count the start of a Latin/Cyrillic word once, even when sampling
 // straddles a wrapped line, an inline element, or a combining accent.
 let node=start.node,offset=start.offset,remaining=64;
 const block=statsBlock(node);
 walker.currentNode=node;
 while(node?.nodeType===Node.TEXT_NODE&&statsBlock(node)===block){
  while(offset>0&&remaining>0){
   remaining--;
   const end=offset--;
   const unit=node.data.charCodeAt(offset),prior=node.data.charCodeAt(offset-1);
   if(unit>=0xdc00&&unit<=0xdfff&&prior>=0xd800&&prior<=0xdbff)offset--;
   const char=node.data.slice(offset,end);
   if(!/[\p{Mn}\p{Mc}]/u.test(char))return char.codePointAt(0);
  }
  if(remaining--<=0)return -1;
  node=walker.previousNode();
  offset=node?.length||0;
 }
 return -1;
}
function statsInterval(start,end){
 if(!start.node.isConnected||end.entry.index<start.entry.index||end.entry.index-start.entry.index>7)return null;
 if(start.entry===end.entry){
  if(start.node===end.node&&start.offset>=end.offset)return null;
  if(start.node.compareDocumentPosition(end.node)&Node.DOCUMENT_POSITION_PRECEDING)return null;
 }
 const pieces=[];
 let length=0,visited=0,preceding=-1;
 for(let index=start.entry.index;index<=end.entry.index;index++){
  const entry=frames.find(e=>e.ready&&e.index===index);
  if(!entry)return null;
  const walker=statsWalker(entry.frame.contentDocument);
  let block=null;
  if(entry===start.entry){
   preceding=statsPreceding(walker,start);
   walker.currentNode=start.node;
   block=statsBlock(start.node);
  }
  let node=entry===start.entry?start.node:walker.nextNode();
  while(node){
   if(++visited>1024)return null;
   if(node.nodeType===Node.TEXT_NODE){
    const nextBlock=statsBlock(node);
    if(nextBlock!==block){pieces.push(' ');length++;block=nextBlock;}
    const from=node===start.node?start.offset:0;
    const to=node===end.node?end.offset:node.length;
    length+=to-from;
    if(length>STATS_LIMIT)return null;
    pieces.push(node.data.slice(from,to));
    if(node===end.node)return {text:pieces.join(''),preceding};
   }else{pieces.push(' ');length++;}
   node=walker.nextNode();
  }
  pieces.push(' ');length++;
 }
 return null;
}
function collectStatsSnapshot(generation){
 const entry=readingEntry();
 const visible=!!entry&&!document.hidden&&!busy&&!restoring&&!viewportChanging()&&chrome.hidden&&!modalOpen()&&!overlay&&!inkSession&&!selected;
 const snapshot={key,flow:true,nav:navigationSerial,auto:!!auto,visible};
 const scrollSample=paged()&&entry?scrollY+entry.frame.contentDocument.defaultView.scrollX:scrollY;
 if(!visible||generation!==statsGeneration||navigationSerial!==statsNavigation){
  resetStatsAnchor();
  statsGeneration=generation;statsNavigation=navigationSerial;
 }
 if(!visible||statsScrollY===scrollSample)return snapshot;
 let current=null;
 for(const frame of frames){
  if(frame.ready&&frame.index>=entry.index&&(current=visibleStatsCaret(frame)))break;
 }
 if(current&&statsAnchor)Object.assign(snapshot,statsInterval(statsAnchor,current));
 statsAnchor=current;
 statsScrollY=scrollSample;
 return snapshot;
}
window.portStatsSnapshot=generation=>{
 const pending=statsBeforeMenu;statsBeforeMenu=null;
 if(pending&&performance.now()-pending.time<4500&&pending.generation===generation&&pending.sample.nav===navigationSerial&&!document.hidden){
  return {...pending.sample,pausedAfter:true};
 }
 return collectStatsSnapshot(generation);
};
function stopAuto(msg=''){if(autoRaf)cancelAnimationFrame(autoRaf);autoRaf=0;auto=null;if(msg)recordStatus(msg);}
function autoBounds(i){return bounds(i);}
function autoStep(now){autoRaf=0;const a=auto;if(!a)return;if(document.hidden||modalOpen()||overlay){stopAuto();return;}if(busy){a.last=now;a.carry=0;autoRaf=requestAnimationFrame(autoStep);return;}
 const b=autoBounds(a.index);if(!b){stopAuto('自动滚动：当前章节不可用');return;}
 const nextIndex=neighborIndex(a.index,1),final=nextIndex>=spine.length;const maxY=Math.max(0,document.documentElement.scrollHeight-innerHeight);const edge=Math.max(0,final&&Number.isFinite(b.hi)?Math.min(b.hi,maxY):b.hi),atEdge=scrollY>=edge-1;
 if(atEdge){a.carry=0;a.last=now;
  if(final){stopAuto('已到达全书末尾');return;}
  if(autoPrefs.stopAtChapterEnd){stopAuto('已到达本章末尾');return;}
  if(a.until===null)a.until=now+autoPrefs.pause*1000;
  if(now>=a.until){const next=frames.find(f=>f.index===nextIndex&&f.ready);if(!next){if(blocked.has(last)){stopAuto('自动滚动：下一节暂不可用（'+blocked.get(last)+'）');return;}if(last===nextIndex&&!pending)extend(1);}
   else{if(mode==='confirm'){if(active!==a.index)resetGate(a.index);if(!gate||gate.dir!==1)arm(1,++serial);if(!release(1,++serial)){autoRaf=requestAnimationFrame(autoStep);return;}}a.index=logicalGroup(nextIndex).start;a.until=null;}}
 }else{a.until=null;const dt=Math.min(100,Math.max(0,now-a.last));a.last=now;a.carry+=dt*autoPrefs.speed/1000;const dy=Math.floor(a.carry);if(dy){a.carry-=dy;const target=Math.min(edge,scrollY+dy);clampTo(target);if(scrollY<target-1&&scrollY>=document.documentElement.scrollHeight-innerHeight-1){if(blocked.has(last)){stopAuto('自动滚动：窗口无法继续加载');return;}schedule();}}}
 schedule();autoRaf=requestAnimationFrame(autoStep);
}
function startAuto(){if(paged())return;if(!spine||busy||modalOpen()||overlay||inkSession)return;const e=frames.find(f=>f.ready&&visible(f));if(!e)return;let index=mode==='confirm'?active:logicalGroup(e.index).start;auto={index,last:performance.now(),carry:0,until:null};autoRaf=requestAnimationFrame(autoStep);}
$('auto-save').onclick=()=>{const speed=$('auto-speed'),pause=$('auto-pause');if(!speed.value.trim()||!pause.value.trim()||!speed.checkValidity()||!pause.checkValidity()){$('auto-status').textContent='请输入有效速度及停顿时间';return;}const next={speed:Number(speed.value),pause:Number(pause.value),stopAtChapterEnd:$('auto-stop-chapter').checked};if(saveAutoPrefs(next))openSettings();else $('auto-status').textContent='保存失败，设置未改变';};
function bindAutoInput(doc){for(const type of ['pointerdown','touchstart','wheel','keydown'])doc.addEventListener(type,ev=>{if(auto&&(chrome.hidden||!ev.target.closest?.('#reader-menu')))stopAuto();},{capture:true,passive:true});}
bindAutoInput(document);document.addEventListener('visibilitychange',()=>{if(document.hidden)stopAuto();});window.addEventListener('pagehide',()=>stopAuto());window.addEventListener('blur',()=>stopAuto());

// Stage 11.0.5.5: advanced fonts and bounded user CSS. Never remap a drawing across
// incompatible layouts. Shadow overlays do not participate in text offsets.
const INK_COLORS=['#252525','#d23c36','#3189dc','#49a85b','#e5b900','#e56a9b'];
const INK_NS='http://www.w3.org/2000/svg';
let inkSession=null;
const inkRound=n=>Math.round(n*10)/10;
function inkContext(e){const doc=e.frame.contentDocument;if(doc.fonts?.status==='loading')return null;return {doc,text:doc.body.textContent,nodes:textNodes(doc)};}
function inkAnchor(e,item,ctx=inkContext(e)){if(!ctx)return null;const {doc,text,nodes}=ctx;let x=0,y=0,w=0,h=0;
 if(item.offset!==null){if(!Number.isInteger(item.offset)||!item.quote||text.slice(item.offset,item.offset+item.quote.length)!==item.quote)return null;let lo=0,hi=nodes.length;while(lo<hi){const mid=(lo+hi)>>>1;if(nodes[mid].end<=item.offset)lo=mid+1;else hi=mid;}const n=nodes[lo];if(!n||n.start>item.offset)return null;const range=doc.createRange();range.setStart(n.n,item.offset-n.start);range.setEnd(n.n,item.offset-n.start+1);const r=range.getBoundingClientRect();if(!r||!r.height)return null;({x,y,width:w,height:h}=r);}
 const cs=doc.defaultView.getComputedStyle(doc.body),b=doc.body.getBoundingClientRect(),a=appearance;
 const extraLayout=[];if(paged())extraLayout.push("paged:"+JSON.stringify([frameGeometry(doc).cols,a.maxWidth,a.maxHeight,barHeight("header"),barHeight("footer")]));if(a.font==='@advanced'||a.userCSS||a.han||a.west){const str=JSON.stringify([a.standard,a.serif,a.sans,a.mono,a.userCSS,...(a.han||a.west?[a.han,a.west]:[])]);let hash=2166136261;for(let i=0;i<str.length;i++)hash=Math.imul(hash^str.charCodeAt(i),16777619);extraLayout.push('advanced:'+String(hash>>>0));}const layout=JSON.stringify([inkRound(e.frame.getBoundingClientRect().width),inkRound(b.height),doc.body.scrollHeight,a.size,a.font,a.line,a.para,a.left,a.right,a.top,a.bottom,cs.fontFamily,cs.fontSize,cs.lineHeight,cs.direction,inkRound(w),inkRound(h),...extraLayout]);
 if(layout.length>4096)return null;return {x,y,layout};
}
function inkGeometry(e,item,ctx){if(item.kind!=='ink'||!item.ink||!Array.isArray(item.ink.points)||!item.ink.points.length||item.ink.points.length>1500||!item.ink.points.every(p=>Array.isArray(p)&&p.length===2&&p.every(n=>typeof n==='number'&&Number.isFinite(n)&&Math.abs(n)<=2000000)))return null;const a=inkAnchor(e,item,ctx);if(!a||a.layout!==item.ink.layout)return null;return {a,points:item.ink.points};}
function inkSvg(doc,item,points,dx=0,dy=0){const pad=12, xs=points.map(p=>p[0]+dx),ys=points.map(p=>p[1]+dy),x=Math.min(...xs)-pad,y=Math.min(...ys)-pad,w=Math.max(...xs)-x+pad,h=Math.max(...ys)-y+pad;const svg=doc.createElementNS(INK_NS,'svg');svg.setAttribute('width',String(w));svg.setAttribute('height',String(h));svg.setAttribute('viewBox',`0 0 ${w} ${h}`);svg.style.cssText=`position:absolute;left:${x}px;top:${y}px;pointer-events:none;overflow:hidden;`;svg.dataset.inkId=item.id||'draft';const path=doc.createElementNS(INK_NS,'path');path.setAttribute('d',xs.map((v,i)=>`${i?'L':'M'}${v-x} ${ys[i]-y}`).join(' ')+(xs.length===1?' l0.01 0':''));path.setAttribute('fill','none');const color=INK_COLORS.includes(item.ink.color)?item.ink.color:INK_COLORS[0];path.setAttribute('stroke',color==='#252525'&&isDark()?'#d1d1d1':color);path.setAttribute('stroke-width',item.ink.tool==='marker'?'13':'2.6');path.setAttribute('stroke-opacity',item.ink.tool==='marker'?'.38':'1');path.setAttribute('stroke-linecap','round');path.setAttribute('stroke-linejoin','round');svg.append(path);return svg;}
function renderInk(e){if(!e.ready||!e.frame.isConnected)return;const doc=e.frame.contentDocument,items=records.items.filter(x=>x.kind==='ink'&&x.chapter===spine[e.index]);let host=e.inkHost;if(!items.length){host?.remove();e.inkHost=null;return;}if(!host){host=doc.createElement('div');host.style.cssText='all:initial!important;position:absolute!important;left:0!important;top:0!important;width:100%!important;height:0!important;overflow:visible!important;pointer-events:none!important;z-index:2147483646!important;';host.attachShadow({mode:'open'});doc.documentElement.append(host);e.inkHost=host;}const r=host.getBoundingClientRect(),layer=host.shadowRoot,ctx=inkContext(e),visibleItems=items.map(item=>[item,inkGeometry(e,item,ctx)]).filter(x=>x[1]);const sig=JSON.stringify([appearance.theme,visibleItems.map(([i,g])=>[i.id,inkRound(g.a.x-r.left),inkRound(g.a.y-r.top)])]);if(e.inkSignature===sig&&layer.childNodes.length===visibleItems.length)return;e.inkSignature=sig;layer.replaceChildren();for(const [item,g] of visibleItems)layer.append(inkSvg(doc,item,g.points,g.a.x-r.left,g.a.y-r.top));}
function repaintInk(){for(const e of frames)renderInk(e);}
function inkItemAt(x,y){const e=frames.find(f=>{const r=f.frame.getBoundingClientRect();return f.ready&&x>=r.left&&x<r.right&&y>=r.top&&y<r.bottom;});if(!e)return null;const r=e.frame.getBoundingClientRect(),doc=e.frame.contentDocument,xx=x-r.left,yy=y-r.top;if(yy<0||yy>=doc.body.getBoundingClientRect().height||doc.fonts?.status==='loading')return null;let offset=null,quote='';try{const c=doc.caretRangeFromPoint(xx,yy),o=c&&offsetOf(doc,c.startContainer,c.startOffset);if(Number.isInteger(o)&&o<doc.body.textContent.length){const q=doc.body.textContent.slice(o,o+40);if(q.trim()){offset=o;quote=q;}}}catch(_){}const item={kind:'ink',chapter:spine[e.index],id:Date.now().toString(36)+'-'+Math.random().toString(36).slice(2,12),created:Date.now(),note:'',offset,quote,ratio:Math.max(0,Math.min(1,yy/Math.max(1,r.height))),ink:{tool:inkSession.tool,color:inkSession.color,layout:'',points:[]}};const a=inkAnchor(e,item);if(!a)return null;item.ink.layout=a.layout;return {e,item,a,r,scroll:scrollY};}
function inkHit(points,x,y,pad){return points.some((p,i)=>{const q=points[i+1]||p,dx=q[0]-p[0],dy=q[1]-p[1],t=Math.max(0,Math.min(1,((x-p[0])*dx+(y-p[1])*dy)/(dx*dx+dy*dy||1)));return Math.hypot(x-p[0]-dx*t,y-p[1]-dy*t)<=pad;});}
function inkCommit(next){const s=inkSession;if(!commit({...records,items:next})) {s.status.textContent=$('record-status').textContent;return false;}s.undo.push(s.previous);if(s.undo.length>20)s.undo.shift();s.previous=null;repaintInk();s.status.textContent='';return true;}
function inkDraftDraw(){const s=inkSession;s.layer.replaceChildren();if(s.draft?.item.ink.points.length){const d=s.draft;s.layer.append(inkSvg(document,d.item,d.item.ink.points,d.r.left+d.a.x,d.r.top+d.a.y));}}
function saveInkDraft(){const s=inkSession;if(!s?.draft)return true;const d=s.draft;if(!d.item.ink.points.length){s.draft=null;inkDraftDraw();return true;}if(records.items.length>=500||records.items.filter(i=>i.kind==='ink').reduce((n,i)=>n+(i.ink?.points?.length||0),0)+d.item.ink.points.length>30000){s.status.textContent='笔迹或记录达到容量上限，请放弃当前笔迹';return false;}s.previous=records.items;if(!inkCommit([...records.items,d.item]))return false;s.draft=null;inkDraftDraw();return true;}
function closeInk(){const s=inkSession;if(!s)return false;if(s.pointer!==null){s.status.textContent='请先结束当前笔划';return true;}if(!saveInkDraft())return true;s.layer.remove();s.bar.remove();chrome.inert=false;strip.inert=false;document.removeEventListener('keydown',s.key,true);inkSession=null;schedule();return true;}
window.portFlowCloseInk=closeInk;
function startInk(){if(inkSession||modalOpen()||overlay)return;if(!spine||busy||pending||!storageOK||!key||!frames.some(e=>e.ready&&visible(e))){recordStatus('章节仍在加载或记录不可用，暂不能手写');return;}resetStatsAnchor();stopAuto();clearSelection();for(const e of frames)e.frame.contentDocument?.getSelection()?.removeAllRanges();const layer=document.createElement('div'),bar=document.createElement('div'),status=document.createElement('span');layer.id='flow-ink-layer';layer.style.cssText=`position:fixed;inset:${Math.max(0,header())}px 0 0;z-index:3;touch-action:none;user-select:none;overflow:hidden;`; // absolute draft coordinates are viewport-relative
 layer.style.top='0'; // capture over full viewport; header is inert while drawing
 bar.id='flow-ink-toolbar';bar.style.cssText='position:fixed;bottom:8px;left:8px;right:8px;z-index:4;display:flex;flex-wrap:wrap;align-items:center;gap:5px;padding:6px;background:var(--paper);color:var(--ink);border:1px solid var(--line);border-radius:8px;';status.setAttribute('role','status');status.style.cssText='flex-basis:100%;font-size:12px;';status.textContent='';const s=inkSession={layer,bar,status,tool:'pen',color:INK_COLORS[0],draft:null,pointer:null,undo:[],previous:null};
 function btn(id,label,fn){const b=document.createElement('button');b.id=id;iconControl(b,{'ink-pen':'pen','ink-marker':'mark','ink-eraser':'eraser','ink-undo':'undo','ink-retry':'retry','ink-done':'save'}[id],label);b.onclick=fn;bar.append(b);return b;}
 const tools=['pen','marker','eraser'].map((t,i)=>btn('ink-'+t,['笔','荧光笔','橡皮'][i],()=>{if(s.draft&&!saveInkDraft())return;s.tool=t;tools.forEach((b,j)=>b.setAttribute('aria-pressed',String(j===i)));}));tools[0].setAttribute('aria-pressed','true');
 const palette=document.createElement('select');palette.id='ink-color';palette.setAttribute('aria-label','笔迹颜色');INK_COLORS.forEach((c,i)=>{const o=document.createElement('option');o.value=c;o.textContent=['深灰','红','蓝','绿','黄','粉'][i];palette.append(o);});palette.onchange=()=>{s.color=palette.value;};bar.append(palette);
 btn('ink-undo','撤销',()=>{if(s.pointer!==null)return;if(s.draft){s.draft=null;inkDraftDraw();s.status.textContent='已放弃未保存笔迹';return;}const prev=s.undo.at(-1);if(prev&&commit({...records,items:prev})){s.undo.pop();repaintInk();s.status.textContent='已撤销';}});
 btn('ink-retry','重试保存',()=>{if(s.pointer===null)saveInkDraft();});btn('ink-done','完成',closeInk);bar.append(status);chrome.inert=true;strip.inert=true;document.body.append(layer,bar);
 function add(ev){const d=s.draft;if(!d)return;if(d.item.ink.points.length>=1500){s.status.textContent='单笔点数已达上限，请松手后继续';return;}const r=d.e.frame.getBoundingClientRect();if(!d.e.frame.isConnected||Math.abs(scrollY-d.scroll)>.5||Math.abs(r.top-d.r.top)>.5||Math.abs(r.width-d.r.width)>.5){s.pointer=null;s.draft=null;inkDraftDraw();s.status.textContent='页面移动，当前笔划已取消';return;}const xx=ev.clientX-r.left,yy=ev.clientY-r.top;if(xx<0||xx>=r.width||yy<0||yy>=Math.min(r.height,d.e.frame.contentDocument.body.getBoundingClientRect().height)||ev.clientY<header())return;const p=[inkRound(xx-d.a.x),inkRound(yy-d.a.y)],last=d.item.ink.points.at(-1);if(!last||Math.hypot(p[0]-last[0],p[1]-last[1])>=1){d.item.ink.points.push(p);inkDraftDraw();}}
 layer.onpointerdown=ev=>{if(s.pointer!==null||ev.button!==0||ev.clientY<header())return;if(s.draft&&!saveInkDraft())return;const d=inkItemAt(ev.clientX,ev.clientY);if(!d){s.status.textContent='此处暂不可书写';return;}ev.preventDefault();if(s.tool==='eraser'){const x=ev.clientX-d.r.left,y=ev.clientY-d.r.top;const hit=records.items.slice().reverse().find(i=>i.chapter===d.item.chapter&&i.kind==='ink'&&(()=>{const g=inkGeometry(d.e,i);return g&&inkHit(g.points,x-g.a.x,y-g.a.y,i.ink.tool==='marker'?13:9);})());if(hit){s.previous=records.items;inkCommit(records.items.filter(i=>i.id!==hit.id));}return;}s.draft=d;s.pointer=ev.pointerId;layer.setPointerCapture(ev.pointerId);add(ev);};
 layer.onpointermove=ev=>{if(ev.pointerId===s.pointer){ev.preventDefault();add(ev);}};layer.onpointerup=ev=>{if(ev.pointerId!==s.pointer)return;add(ev);s.pointer=null;saveInkDraft();};layer.onpointercancel=layer.onlostpointercapture=ev=>{if(ev.pointerId===s.pointer){s.pointer=null;s.draft=null;inkDraftDraw();s.status.textContent='笔划已取消';}};
 layer.addEventListener('wheel',ev=>ev.preventDefault(),{passive:false});s.key=ev=>{if(ev.key==='Escape'){ev.preventDefault();closeInk();}else if(['PageDown','PageUp','ArrowDown','ArrowUp','Home','End',' '].includes(ev.key)&&!ev.target.closest?.('button,select'))ev.preventDefault();};document.addEventListener('keydown',s.key,true);
}

window.addEventListener('resize',()=>{if(inkSession?.pointer!==null&&inkSession){inkSession.pointer=null;inkSession.draft=null;inkDraftDraw();inkSession.status.textContent='排版变化，当前笔划已取消';}});

applyTheme(document.documentElement);setInterval(refreshRunning,30000);collectFonts();refreshColorPicker();if(appearance.font===DEFAULT_FONT&&/^https?:$/.test(location.protocol)){const link=document.createElement('link');link.rel='preload';link.as='font';link.type='font/woff2';link.crossOrigin='anonymous';link.href='/__system_font__/900001';document.head.append(link);}if(appearance.font==='@advanced'||appearance.font!==DEFAULT_FONT&&!appearance.font.startsWith('@')||appearance.han||appearance.west)loadFontCatalog();
(async()=>{try{const {data}=await boundedJson('/manifest',16*1024*1024);[manifest,meta]=data;spine=manifest.spine;if(!Array.isArray(spine)||!spine.length||manifest.is_comic||manifest.has_smil)throw Error('本书暂不适用于连续阅读');indexSpine();window.portBook.title=meta?.title||'书衡';buildReviewGroups();buildToc();const explicit=flowReturn(),restore=explicit||records.position;if(restore&&spineContains(restore.chapter)){await locate(restore);}else await go(0);crossReady=true;await consumeCross();
 }catch(e){status('无法启动连续阅读器：'+e.message+'。原书及阅读记录已保留。');}})();
})();
